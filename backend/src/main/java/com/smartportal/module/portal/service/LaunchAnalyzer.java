package com.smartportal.module.portal.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.portal.dto.LaunchConfig;
import com.smartportal.module.portal.dto.LaunchConfig.ProjectDraft;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 分析本机上的一个项目目录：判断它是什么类型、该用什么命令启动、监听哪个端口、依赖哪些服务地址。
 * 只读取项目根目录下的配置文件，不读取依赖目录。
 */
@Component
public class LaunchAnalyzer {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_FILE_CHARS = 200_000;
    private static final Pattern URL = Pattern.compile("https?://[^\\s\"'`),;]+");
    private static final Pattern HOST_PORT = Pattern.compile("^https?://([\\w.\\-:\\[\\]]+?)(?::(\\d+))?(?:[/?#]|$)");
    private static final Pattern VITE_PORT = Pattern.compile("\\bport\\s*:\\s*(\\d{2,5})");
    private static final Pattern SCRIPT_PORT = Pattern.compile("--port[= ](\\d{2,5})");
    private static final Pattern ENV_PORT = Pattern.compile("^\\s*(?:PORT|VITE_PORT|NEXT_PORT|NUXT_PORT|SERVER_PORT)\\s*=\\s*(\\d{2,5})",
            Pattern.MULTILINE);
    /** 环境变量里指向接口地址的变量（只读取这类行，不读取密钥） */
    private static final Pattern ENV_API_URL = Pattern.compile("^\\s*[A-Z_]*(?:API|BASE|SERVER|BACKEND|HOST|URL)[A-Z_]*\\s*=\\s*(.+)$",
            Pattern.MULTILINE);
    private static final String[] CONFIG_FILES = {
            "vite.config.ts", "vite.config.js", "vite.config.mjs", "next.config.js", "next.config.mjs", "next.config.ts",
            "nuxt.config.ts", "nuxt.config.js", "vue.config.js", "webpack.config.js", "svelte.config.js", "astro.config.mjs"};
    private static final String[] ENV_FILES = {".env", ".env.local", ".env.development", ".env.development.local"};
    private static final List<String> DEV_SCRIPTS = List.of("dev", "start", "serve", "dev:server", "server");
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "0.0.0.0", "[::1]", "::1");

    public ProjectDraft analyze(String dir) {
        Path root = requireDir(dir);
        List<String> notes = new ArrayList<>();
        String kind = "unknown", command = null, pm = null;
        boolean installNeeded = false;

        if (Files.isRegularFile(root.resolve("package.json"))) {
            kind = "node";
            pm = packageManager(root);
            JsonNode pkg = readJson(root.resolve("package.json"));
            JsonNode scripts = pkg.path("scripts");
            for (String s : DEV_SCRIPTS) {
                if (scripts.has(s) && !scripts.path(s).asText().isBlank()) {
                    command = pm + " run " + s;
                    break;
                }
            }
            if (command == null && !pkg.path("main").asText("").isBlank()) {
                command = "node " + pkg.path("main").asText();
            }
            if (command == null) {
                notes.add("没有找到启动脚本，请手动填写启动命令");
            }
            boolean hasDeps = pkg.path("dependencies").size() > 0 || pkg.path("devDependencies").size() > 0;
            if (hasDeps && !Files.isDirectory(root.resolve("node_modules"))) {
                installNeeded = true;
                notes.add("尚未安装依赖，启动前需要先执行 " + pm + " install");
            }
        } else if (Files.isRegularFile(root.resolve("pom.xml"))) {
            kind = "java";
            String pom = read(root.resolve("pom.xml"));
            String runner = Files.isRegularFile(root.resolve("mvnw.cmd")) || Files.isRegularFile(root.resolve("mvnw")) ? "mvnw" : "mvn";
            if (pom.contains("spring-boot-maven-plugin")) {
                command = runner + " spring-boot:run";
            } else {
                notes.add("Java 项目中没有发现 Spring Boot 插件，请手动填写启动命令");
            }
            notes.add("需要本机已安装 JDK 与 Maven");
        } else if (Files.isRegularFile(root.resolve("compose.yaml")) || Files.isRegularFile(root.resolve("docker-compose.yml"))
                || Files.isRegularFile(root.resolve("docker-compose.yaml"))) {
            kind = "docker";
            command = "docker compose up -d";
        } else {
            String script = firstExisting(root, "start.bat", "start.sh", "run.bat", "run.sh", "dev.bat", "dev.sh", "serve.bat");
            if (script != null) {
                kind = "script";
                command = script.endsWith(".sh") ? "sh " + script : script;
            } else if (Files.isRegularFile(root.resolve("requirements.txt")) || Files.isRegularFile(root.resolve("pyproject.toml"))) {
                kind = "python";
                for (String[] e : List.of(new String[]{"manage.py", "python manage.py runserver"},
                        new String[]{"app.py", "python app.py"}, new String[]{"main.py", "python main.py"},
                        new String[]{"server.py", "python server.py"}, new String[]{"api.py", "python api.py"})) {
                    if (Files.isRegularFile(root.resolve(e[0]))) {
                        command = e[1];
                        break;
                    }
                }
                if (command == null) {
                    notes.add("没有找到入口文件，请手动填写启动命令");
                }
                notes.add("Python 项目请确认使用了正确的环境（例如 conda 环境）");
            } else {
                notes.add("没有识别出项目类型，请手动填写启动命令");
            }
        }
        if (!"docker".equals(kind) && Files.isRegularFile(root.resolve("compose.yaml"))) {
            notes.add("目录中还有 compose.yaml，如需请另行启动");
        }

        List<ProjectDraft.Dep> deps = new ArrayList<>();
        Integer listenPort = null;
        Set<String> seen = new LinkedHashSet<>();
        for (Snippet snippet : snippets(root)) {
            if (listenPort == null) {
                Matcher m = VITE_PORT.matcher(snippet.text());
                listenPort = m.find() ? Integer.valueOf(m.group(1)) : null;
            }
            if (listenPort == null) {
                Matcher m = ENV_PORT.matcher(snippet.text());
                listenPort = m.find() ? Integer.valueOf(m.group(1)) : null;
            }
            for (String url : urls(snippet.text())) {
                if (!seen.add(url)) {
                    continue;
                }
                Matcher h = HOST_PORT.matcher(url);
                if (!h.find()) {
                    continue;
                }
                String host = h.group(1).toLowerCase();
                Integer port = h.group(2) != null ? Integer.valueOf(h.group(2)) : url.startsWith("https") ? 443 : 80;
                boolean local = LOCAL_HOSTS.contains(host);
                if (!local && !snippet.env()) {
                    continue;
                }
                deps.add(new ProjectDraft.Dep(url, port, local, local && portOpen(port)));
            }
        }
        if (listenPort == null && "node".equals(kind) && Files.isRegularFile(root.resolve("package.json"))) {
            String depsText = read(root.resolve("package.json"));
            if (depsText.contains("\"vite\"")) {
                listenPort = 5173;
            } else if (depsText.contains("\"next\"")) {
                listenPort = 3000;
            }
        }
        if (listenPort != null && portOpen(listenPort)) {
            notes.add("端口 " + listenPort + " 已被占用，项目可能已在运行");
        }

        String name = root.getFileName() == null ? dir : root.getFileName().toString();
        if ("node".equals(kind)) {
            String n = readJson(root.resolve("package.json")).path("name").asText("");
            name = n.isBlank() ? name : n;
        }
        return new ProjectDraft(root.toString(), name, kind, pm, command, installNeeded, listenPort, deps, notes);
    }

    /** 安装依赖的命令（仅 Node 项目需要） */
    public String installCommand(String dir) {
        Path root = requireDir(dir);
        if (!Files.isRegularFile(root.resolve("package.json"))) {
            throw new BusinessException(ErrorCode.LAUNCH_INVALID, "只有 Node 项目支持在这里安装依赖");
        }
        return packageManager(root) + " install";
    }

    /** 校验目录：必须是本机已存在的绝对路径 */
    static Path requireDir(String dir) {
        if (dir == null || dir.isBlank()) {
            throw new BusinessException(ErrorCode.LAUNCH_INVALID, "请填写项目目录");
        }
        Path p = Paths.get(dir.trim()).normalize();
        if (!p.isAbsolute() || !Files.isDirectory(p)) {
            throw new BusinessException(ErrorCode.LAUNCH_INVALID, "目录不存在：" + dir.trim());
        }
        return p;
    }

    static boolean portOpen(int port) {
        if (port < 1 || port > 65535) {
            return false;
        }
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 300);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String packageManager(Path root) {
        if (Files.isRegularFile(root.resolve("pnpm-lock.yaml"))) return "pnpm";
        if (Files.isRegularFile(root.resolve("yarn.lock"))) return "yarn";
        if (Files.isRegularFile(root.resolve("bun.lockb")) || Files.isRegularFile(root.resolve("bun.lock"))) return "bun";
        return "npm";
    }

    private static String firstExisting(Path root, String... names) {
        for (String n : names) {
            if (Files.isRegularFile(root.resolve(n))) {
                return n;
            }
        }
        return null;
    }

    private record Snippet(String text, boolean env) {
    }

    /** 参与分析的内容：构建配置取全文；环境文件只取接口地址与端口两类行，不读取密钥 */
    private static List<Snippet> snippets(Path root) {
        List<Snippet> out = new ArrayList<>();
        for (String f : CONFIG_FILES) {
            if (Files.isRegularFile(root.resolve(f))) {
                out.add(new Snippet(read(root.resolve(f)), false));
            }
        }
        StringBuilder env = new StringBuilder();
        for (String f : ENV_FILES) {
            if (!Files.isRegularFile(root.resolve(f))) {
                continue;
            }
            String text = read(root.resolve(f));
            Matcher urls = ENV_API_URL.matcher(text);
            while (urls.find()) {
                env.append(urls.group(1)).append('\n');
            }
            Matcher ports = ENV_PORT.matcher(text);
            while (ports.find()) {
                env.append("PORT=").append(ports.group(1)).append('\n');
            }
        }
        if (Files.isRegularFile(root.resolve("package.json"))) {
            JsonNode pkg = readJson(root.resolve("package.json"));
            JsonNode proxy = pkg.path("proxy");
            if (proxy.isTextual()) {
                env.append(proxy.asText()).append('\n');
            }
            // 启动脚本里的端口写法（如 vite --port 5180）也代表项目监听的端口
            for (String s : DEV_SCRIPTS) {
                String script = pkg.path("scripts").path(s).asText("");
                Matcher m = SCRIPT_PORT.matcher(script);
                if (m.find()) {
                    out.add(new Snippet("port: " + m.group(1), false));
                    break;
                }
            }
        }
        if (env.length() > 0) {
            out.add(new Snippet(env.toString(), true));
        }
        return out;
    }

    private static List<String> urls(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = URL.matcher(text);
        while (m.find()) {
            out.add(m.group().replaceAll("/+$", ""));
        }
        return out;
    }

    private static String read(Path file) {
        try {
            String s = Files.readString(file, StandardCharsets.UTF_8);
            return s.length() > MAX_FILE_CHARS ? s.substring(0, MAX_FILE_CHARS) : s;
        } catch (IOException | java.io.UncheckedIOException e) {
            return "";
        }
    }

    private static JsonNode readJson(Path file) {
        try {
            return JSON.readTree(read(file));
        } catch (Exception e) {
            return JSON.createObjectNode();
        }
    }
}
