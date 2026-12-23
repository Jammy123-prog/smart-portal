package com.smartportal.module.portal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.portal.dto.LaunchConfig;
import com.smartportal.module.portal.dto.LaunchConfig.LaunchService;
import com.smartportal.module.portal.entity.AppDO;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按应用的启动方案在本机启动服务，并跟踪每个服务的状态与日志。
 * 由门户启动的进程可以在这里停止；不是门户启动的进程只识别、不处理。
 */
@Service
public class LaunchManager {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int LOG_LINES = 200;
    private static final int RETURNED_LINES = 80;
    private static final int MAX_SERVICES = 8;
    private static final int MAX_TASKS = 8;
    private static final HttpClient HTTP = HttpClient.newBuilder()
            // 固定用 HTTP/1.1，避免 http:// 健康检查地址因 HTTP/2 升级请求头而不响应
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().startsWith("windows");

    public static final String STOPPED = "STOPPED";
    public static final String STARTING = "STARTING";
    public static final String RUNNING = "RUNNING";
    public static final String FAILED = "FAILED";

    public enum RunState {IDLE, STARTING, STOPPING}

    public record ServiceStatus(String name, String state, String message, Long pid, List<String> log) {
    }

    public record TaskStatus(String dir, String command, boolean running, Integer exitCode, List<String> log) {
    }

    public record AppStatus(boolean configured, RunState run, String message, List<ServiceStatus> services,
                            boolean ready, List<TaskStatus> tasks) {
        public boolean isBusy() {
            return run == RunState.STARTING || run == RunState.STOPPING;
        }
    }

    /** 一次启动过程中单个服务的状态与日志 */
    private static final class Svc {
        volatile String state = STOPPED;
        volatile String message = "";
        volatile Process process;
        /** 产生该进程的服务配置 */
        volatile LaunchService def;
        final Deque<String> log = new ArrayDeque<>();

        void add(String line) {
            synchronized (log) {
                if (log.size() >= LOG_LINES) {
                    log.pollFirst();
                }
                log.addLast(line);
            }
        }

        List<String> tail() {
            synchronized (log) {
                int from = Math.max(0, log.size() - RETURNED_LINES);
                List<String> all = new ArrayList<>(log);
                return all.subList(from, all.size());
            }
        }

        boolean alive() {
            return process != null && process.isAlive();
        }
    }

    private static final class Task {
        final String dir;
        final String command;
        volatile boolean running = true;
        volatile Integer exitCode;
        final Deque<String> log = new ArrayDeque<>();
        volatile Process process;

        Task(String dir, String command) {
            this.dir = dir;
            this.command = command;
        }

        List<String> tail() {
            synchronized (log) {
                List<String> all = new ArrayList<>(log);
                int from = Math.max(0, all.size() - RETURNED_LINES);
                return all.subList(from, all.size());
            }
        }
    }

    private static final class Run {
        final Map<String, Svc> services = new LinkedHashMap<>();
        volatile RunState state = RunState.STARTING;
        volatile String message = "正在启动";

        /** 新一轮启动沿用上一轮仍在运行的进程，这样之后仍然可以停止它们 */
        Run(LaunchConfig config, Run previous) {
            for (LaunchService s : config.services()) {
                Svc v = new Svc();
                Svc old = previous == null ? null : previous.services.get(s.name());
                if (old != null && old.alive()) {
                    v.process = old.process;
                    v.def = old.def;
                }
                services.put(s.name(), v);
            }
        }
    }

    private final Map<Long, Run> runs = new ConcurrentHashMap<>();
    private final Map<String, Task> tasks = new LinkedHashMap<>();

    private final LaunchAnalyzer analyzer;

    public LaunchManager(LaunchAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    /** 解析应用保存的启动方案；内容损坏时视为未配置 */
    public LaunchConfig configOf(AppDO app) {
        if (app == null || app.getLaunchConfig() == null || app.getLaunchConfig().isBlank()) {
            return LaunchConfig.empty();
        }
        try {
            LaunchConfig c = JSON.readValue(app.getLaunchConfig(), LaunchConfig.class);
            return c == null || c.services() == null ? LaunchConfig.empty() : c;
        } catch (Exception e) {
            return LaunchConfig.empty();
        }
    }

    /** 保存前校验：目录必须真实存在，字段长度与取值范围受限 */
    public LaunchConfig validate(LaunchConfig config) {
        if (config == null || config.services() == null) {
            return LaunchConfig.empty();
        }
        if (config.services().size() > MAX_SERVICES) {
            throw new BusinessException(ErrorCode.LAUNCH_INVALID, "一个应用最多配置 " + MAX_SERVICES + " 个服务");
        }
        List<LaunchService> out = new ArrayList<>();
        for (LaunchService s : config.services()) {
            if (s == null) {
                continue;
            }
            String name = trim(s.name());
            if (name.isEmpty() || name.length() > 32) {
                throw new BusinessException(ErrorCode.LAUNCH_INVALID, "服务名称不能为空且不超过 32 字");
            }
            String dir = LaunchAnalyzer.requireDir(s.dir()).toString();
            String command = trim(s.command());
            if (command.isEmpty() || command.length() > 500) {
                throw new BusinessException(ErrorCode.LAUNCH_INVALID, "「" + name + "」的启动命令不能为空且不超过 500 字");
            }
            String healthUrl = trim(s.healthUrl());
            if (!healthUrl.isEmpty() && !healthUrl.matches("https?://\\S+")) {
                throw new BusinessException(ErrorCode.LAUNCH_INVALID, "「" + name + "」的就绪探测地址须以 http:// 或 https:// 开头");
            }
            if (s.port() != null && (s.port() < 1 || s.port() > 65535)) {
                throw new BusinessException(ErrorCode.LAUNCH_INVALID, "「" + name + "」的端口须在 1 到 65535 之间");
            }
            if (s.waitSeconds() != null && (s.waitSeconds() < 1 || s.waitSeconds() > 300)) {
                throw new BusinessException(ErrorCode.LAUNCH_INVALID, "「" + name + "」的等待时间须在 1 到 300 秒之间");
            }
            Map<String, String> env = new LinkedHashMap<>();
            if (s.env() != null) {
                s.env().forEach((k, v) -> {
                    if (trim(k).isEmpty()) {
                        throw new BusinessException(ErrorCode.LAUNCH_INVALID, "环境变量名不能为空");
                    }
                    env.put(k.trim(), v == null ? "" : v);
                });
            }
            out.add(new LaunchService(name, dir, command, env, healthUrl, s.port(), s.waitSeconds(), s.isRequired()));
        }
        return new LaunchConfig(List.copyOf(out));
    }

    public AppStatus status(AppDO app) {
        LaunchConfig config = configOf(app);
        Run run = app == null ? null : runs.get(app.getId());
        List<ServiceStatus> list = new ArrayList<>();
        boolean ready = true;
        for (LaunchService s : config.services()) {
            Svc v = run == null ? null : run.services.get(s.name());
            list.add(new ServiceStatus(s.name(), stateOf(s, v), messageOf(s, v), v != null && v.alive() ? v.process.pid() : null,
                    v == null ? List.of() : v.tail()));
            if (s.isRequired() && !RUNNING.equals(stateOf(s, v))) {
                ready = false;
            }
        }
        RunState state = run == null ? RunState.IDLE : run.state;
        String message = run == null || state == RunState.IDLE && run.message == null ? "" : String.valueOf(run.message);
        List<TaskStatus> ts = new ArrayList<>();
        synchronized (tasks) {
            tasks.values().forEach(t -> ts.add(new TaskStatus(t.dir, t.command, t.running, t.exitCode, t.tail())));
        }
        return new AppStatus(!config.hasNoServices(), state, message, list, ready && !config.hasNoServices(), List.copyOf(ts));
    }

    /** 开始启动；真正的启动过程在后台进行，进度通过 status 查询 */
    public AppStatus start(AppDO app) {
        LaunchConfig config = configOf(app);
        if (config.hasNoServices()) {
            throw new BusinessException(ErrorCode.LAUNCH_NOT_CONFIGURED);
        }
        Run run;
        synchronized (this) {
            Run old = runs.get(app.getId());
            if (old != null && (old.state == RunState.STARTING || old.state == RunState.STOPPING)) {
                throw new BusinessException(ErrorCode.LAUNCH_BUSY);
            }
            run = new Run(config, old);
            // 排在后面的服务先显示为等待启动
            run.services.values().forEach(v -> {
                if (!v.alive()) {
                    v.state = STARTING;
                    v.message = "等待启动";
                }
            });
            runs.put(app.getId(), run);
        }
        Thread.ofVirtual().start(() -> doStart(config, run));
        return status(app);
    }

    /** 停止本次由门户启动的进程（连同它们的子进程） */
    public AppStatus stop(AppDO app) {
        Run run = runs.get(app.getId());
        if (run == null) {
            return status(app);
        }
        synchronized (this) {
            if (run.state == RunState.STARTING) {
                throw new BusinessException(ErrorCode.LAUNCH_BUSY, "正在启动中，请稍候再停止");
            }
            run.state = RunState.STOPPING;
        }
        List<Thread> killers = new ArrayList<>();
        run.services.forEach((name, v) -> {
            if (v.alive()) {
                killers.add(Thread.ofVirtual().start(() -> {
                    kill(v.process, v.def);
                    v.state = STOPPED;
                    v.message = "已停止";
                }));
            } else if (RUNNING.equals(v.state)) {
                v.message = "不是门户启动的进程，未停止";
            }
        });
        joinAll(killers);
        run.state = RunState.IDLE;
        run.message = "已停止由门户启动的服务";
        return status(app);
    }

    /** 在项目目录执行安装依赖的命令，结果通过 status 查询 */
    public void install(String dir) {
        String command = analyzer.installCommand(dir);
        String key = LaunchAnalyzer.requireDir(dir).toString();
        synchronized (tasks) {
            Task old = tasks.get(key);
            if (old != null && old.running) {
                throw new BusinessException(ErrorCode.LAUNCH_BUSY, "该目录正在安装依赖");
            }
            // 只保留最近几条任务的日志
            tasks.values().removeIf(t -> !t.running);
            tasks.put(key, new Task(key, command));
        }
        Task task = tasks.get(key);
        try {
            task.process = spawn(key, command, Map.of(), task.log);
        } catch (IOException e) {
            task.running = false;
            task.exitCode = -1;
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                task.exitCode = task.process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                task.running = false;
            }
        });
    }

    private void doStart(LaunchConfig config, Run run) {
        List<Svc> started = new ArrayList<>();
        for (LaunchService s : config.services()) {
            Svc v = run.services.get(s.name());
            // 上一轮由门户启动且仍在运行的进程：直接沿用，不重复启动
            if (v.alive() || Boolean.TRUE.equals(isUp(s))) {
                v.state = RUNNING;
                v.message = "已在运行";
                continue;
            }
            v.state = STARTING;
            v.message = "正在启动";
            synchronized (v.log) {
                v.log.clear();
            }
            try {
                v.process = spawn(s.dir(), s.command(), s.env(), v.log);
                v.def = s;
            } catch (IOException e) {
                fail(run, started, s, v, "无法启动：" + shorten(e));
                return;
            }
            started.add(v);
            String problem = waitReady(s, v);
            if (problem != null) {
                v.state = FAILED;
                v.message = problem;
                if (s.isRequired()) {
                    rollback(started);
                    run.state = RunState.IDLE;
                    run.message = "「" + s.name() + "」启动失败：" + problem;
                    return;
                }
                continue;
            }
            v.state = RUNNING;
            v.message = hasProbe(s) ? "已就绪" : "进程运行中（未设置就绪探测）";
        }
        run.state = RunState.IDLE;
        run.message = "服务已全部启动";
    }

    private void fail(Run run, List<Svc> started, LaunchService s, Svc v, String problem) {
        v.state = FAILED;
        v.message = problem;
        if (s.isRequired()) {
            rollback(started);
            run.state = RunState.IDLE;
            run.message = "「" + s.name() + "」启动失败：" + problem;
        }
    }

    /** 启动中途失败时，把本次刚拉起的进程全部停止，避免留下占用端口的残留进程 */
    private void rollback(List<Svc> started) {
        List<Thread> killers = new ArrayList<>();
        for (Svc v : started) {
            if (v.alive()) {
                killers.add(Thread.ofVirtual().start(() -> {
                    kill(v.process, v.def);
                    v.state = FAILED;
                    v.message = "启动未完成，已停止";
                }));
            }
        }
        joinAll(killers);
    }

    /** 等待服务就绪；返回 null 表示已就绪，否则返回失败原因 */
    private String waitReady(LaunchService s, Svc v) {
        if (!hasProbe(s)) {
            // 没有就绪探测：只确认进程在短暂等待后仍然存活
            sleep(3000);
            return v.alive() ? null : "进程已退出，退出码 " + v.process.exitValue();
        }
        long deadline = System.currentTimeMillis() + s.waitSec() * 1000L;
        while (System.currentTimeMillis() < deadline) {
            // 先看进程是否还在，避免端口被别的进程占用时把启动失败误判为就绪
            if (!v.alive()) {
                return "进程已退出，退出码 " + v.process.exitValue();
            }
            if (Boolean.TRUE.equals(isUp(s))) {
                return null;
            }
            sleep(500);
        }
        return "等待 " + s.waitSec() + " 秒后仍未就绪，请查看日志";
    }

    /** 是否配置了就绪探测（地址或端口） */
    private static boolean hasProbe(LaunchService s) {
        return (s.healthUrl() != null && !s.healthUrl().isBlank()) || s.port() != null;
    }

    private static void joinAll(List<Thread> threads) {
        for (Thread t : threads) {
            try {
                t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** 服务是否已在提供服务：有探测地址或端口时按其判断，都没有时返回 null */
    private static Boolean isUp(LaunchService s) {
        if (s.healthUrl() != null && !s.healthUrl().isBlank()) {
            try {
                HTTP.send(HttpRequest.newBuilder(URI.create(s.healthUrl()))
                        .timeout(Duration.ofSeconds(2))
                        .GET().build(), HttpResponse.BodyHandlers.discarding());
                return true;
            } catch (Exception e) {
                return false;
            }
        }
        if (s.port() != null) {
            return LaunchAnalyzer.portOpen(s.port());
        }
        return null;
    }

    private Process spawn(String dir, String command, Map<String, String> env, Deque<String> log) throws IOException {
        List<String> cmd = WINDOWS ? List.of("cmd", "/c", command) : List.of("sh", "-c", command);
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(new File(dir)).redirectErrorStream(true);
        if (env != null) {
            env.forEach((k, val) -> {
                if (val == null || val.isEmpty()) {
                    pb.environment().remove(k);
                } else {
                    pb.environment().put(k, val);
                }
            });
        }
        Process p = pb.start();
        Thread.ofVirtual().start(() -> pump(p, log));
        return p;
    }

    private void pump(Process p, Deque<String> log) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                synchronized (log) {
                    if (log.size() >= LOG_LINES) {
                        log.pollFirst();
                    }
                    log.addLast(line);
                }
            }
        } catch (IOException ignored) {
            // 进程结束后流会关闭
        }
    }

    /** 结束进程及其全部子进程（开发服务器通常会再派生 node 等子进程） */
    private static void kill(Process p, LaunchService def) {
        ProcessHandle h = p.toHandle();
        List<ProcessHandle> children = h.descendants().toList();
        children.forEach(ProcessHandle::destroyForcibly);
        h.destroyForcibly();
        try {
            p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // 等端口真正释放，否则紧接着的状态查询会把它误判为仍在运行
        if (def != null && (def.port() != null || (def.healthUrl() != null && !def.healthUrl().isBlank()))) {
            long deadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < deadline && Boolean.TRUE.equals(isUp(def))) {
                sleep(150);
            }
        }
    }

    private static String stateOf(LaunchService s, Svc v) {
        if (v != null && v.alive()) {
            return v.state;
        }
        if (Boolean.TRUE.equals(isUp(s))) {
            return RUNNING;
        }
        if (v != null && FAILED.equals(v.state) && !v.alive()) {
            return FAILED;
        }
        if (v != null && RUNNING.equals(v.state)) {
            return STOPPED;
        }
        return v == null ? STOPPED : v.state;
    }

    private static String messageOf(LaunchService s, Svc v) {
        String state = stateOf(s, v);
        if (v != null && v.alive()) {
            return v.message;
        }
        if (RUNNING.equals(state)) {
            return "已在运行（不是门户启动的进程）";
        }
        if (v != null && STOPPED.equals(state) && RUNNING.equals(v.state)) {
            return "进程已退出";
        }
        return v == null ? "" : v.message;
    }

    private static String shorten(IOException e) {
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
