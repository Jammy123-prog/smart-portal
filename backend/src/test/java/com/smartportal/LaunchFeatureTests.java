package com.smartportal;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 应用一键启动：目录分析、启动方案、启动 / 停止与权限 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:portal-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class LaunchFeatureTests {

    @Autowired
    private MockMvc mvc;

    private static final List<String> MY_APPS = List.of("一键启动", "启动校验", "启动失败回滚");

    /** 删除本类创建的应用，避免影响其他用例对应用列表的断言 */
    @org.junit.jupiter.api.AfterEach
    void cleanUp() throws Exception {
        if (token == null) {
            return;
        }
        for (Map<String, Object> a : (List<Map<String, Object>>) (List<?>) JsonPath.read(
                ok(get("/api/portal/apps").header("Authorization", token)), "$.data")) {
            if (MY_APPS.contains(String.valueOf(a.get("name")))) {
                ok(delete("/api/portal/apps/" + a.get("id")).header("Authorization", token));
            }
        }
    }

    @TempDir
    private Path temp;

    private String token;

    private void login() throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        token = "Bearer " + JsonPath.read(body, "$.data.token");
    }

    private MvcResult send(RequestBuilder req) throws Exception {
        return mvc.perform(req).andReturn();
    }

    private String ok(RequestBuilder req) throws Exception {
        return mvc.perform(req).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private int code(RequestBuilder req) throws Exception {
        return JsonPath.read(send(req).getResponse().getContentAsString(StandardCharsets.UTF_8), "$.code");
    }

    private String app(String name) throws Exception {
        String json = ok(post("/api/portal/apps").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\":1,\"name\":\"" + name + "\",\"url\":\"http://127.0.0.1:1/\"}"));
        return String.valueOf(((Number) JsonPath.read(json, "$.data.id")).longValue());
    }

    /** JDK 自带的小型静态文件服务器，用来充当被启动的服务 */
    private static String webServerCommand(int port) {
        String exe = System.getProperty("os.name", "").toLowerCase().startsWith("windows") ? "jwebserver.exe" : "jwebserver";
        return "\"" + Path.of(System.getProperty("java.home"), "bin", exe).toString().replace("\\", "/") + "\" -p " + port + " -b 127.0.0.1";
    }

    private static int freePort() throws Exception {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    private String save(String appId, String servicesJson) throws Exception {
        String r = ok(put("/api/portal/apps/" + appId + "/launch").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"services\":[" + servicesJson + "]}"));
        return r;
    }

    private String service(String name, String command, int port, boolean required) {
        return "{\"name\":\"" + name + "\",\"dir\":\"" + temp.toString().replace("\\", "/") + "\",\"command\":\"" + command.replace("\"", "\\\"")
                + "\",\"port\":" + (port > 0 ? String.valueOf(port) : "null") + ",\"waitSeconds\":20,\"required\":" + required + "}";
    }

    /** 等待后台启动过程结束 */
    private Map<String, Object> waitUntilIdle(String appId) throws Exception {
        long deadline = System.currentTimeMillis() + 40_000;
        while (System.currentTimeMillis() < deadline) {
            Map<String, Object> st = JsonPath.read(ok(get("/api/portal/apps/" + appId + "/launch/status").header("Authorization", token)), "$.data");
            if (!"STARTING".equals(st.get("run")) && !"STOPPING".equals(st.get("run"))) {
                return st;
            }
            Thread.sleep(300);
        }
        throw new AssertionError("启动过程没有在限定时间内结束");
    }

    @Test
    void analyzerDescribesALocalProject() throws Exception {
        login();
        Files.writeString(temp.resolve("package.json"),
                "{\"name\":\"demo-web\",\"scripts\":{\"dev\":\"vite --port 5199\"},\"dependencies\":{\"vue\":\"^3.0.0\"}}");
        Files.writeString(temp.resolve("vite.config.js"),
                "export default { server: { proxy: { '/api': { target: 'http://localhost:5999' } } } }");
        Files.writeString(temp.resolve(".env"), "VITE_API_BASE_URL=http://10.0.0.8:9000\nSECRET_KEY=should-not-be-read");

        String json = ok(post("/api/portal/apps/launch/analyze").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"dir\":\"" + temp.toString().replace("\\", "/") + "\"}"));

        assertThat(JsonPath.<String>read(json, "$.data.name")).isEqualTo("demo-web");
        assertThat(JsonPath.<String>read(json, "$.data.kind")).isEqualTo("node");
        assertThat(JsonPath.<String>read(json, "$.data.command")).isEqualTo("npm run dev");
        assertThat(JsonPath.<Boolean>read(json, "$.data.installNeeded")).isTrue();
        assertThat(JsonPath.<Integer>read(json, "$.data.listenPort")).isEqualTo(5199);
        List<Map<String, Object>> deps = JsonPath.read(json, "$.data.dependsOn");
        assertThat(deps).extracting(d -> d.get("port")).containsExactlyInAnyOrder(5999, 9000);
        assertThat((Boolean) deps.get(0).get("listening")).isEqualTo(false);
        assertThat(json).doesNotContain("should-not-be-read");
    }

    @Test
    void invalidConfigIsRejectedAndOnlyAdminCanEdit() throws Exception {
        login();
        String id = app("启动校验");
        // 目录不存在
        assertThat(code(put("/api/portal/apps/" + id + "/launch").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"services\":[{\"name\":\"x\",\"dir\":\"Z:/no/such/dir\",\"command\":\"npm run dev\"}]}")))
                .isEqualTo(3012);
        // 命令为空
        assertThat(code(put("/api/portal/apps/" + id + "/launch").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"services\":[{\"name\":\"x\",\"dir\":\"" + temp.toString().replace("\\", "/") + "\",\"command\":\" \"}]}")))
                .isEqualTo(3012);

        String username = "launcher_" + System.currentTimeMillis();
        mvc.perform(post("/api/users").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"pass123\"}"));
        String user = "Bearer " + JsonPath.read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"pass123\"}"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.data.token");
        // 普通用户不能查看启动方案、不能分析目录
        mvc.perform(get("/api/portal/apps/" + id + "/launch").header("Authorization", user)).andExpect(status().isForbidden());
        mvc.perform(post("/api/portal/apps/launch/analyze").header("Authorization", user)
                .contentType(MediaType.APPLICATION_JSON).content("{\"dir\":\"C:/\"}")).andExpect(status().isForbidden());
        // 普通用户可以看到应用列表，但看不到启动方案内容，只知道能否启动
        String list = ok(get("/api/portal/apps/enabled").header("Authorization", user));
        assertThat(list).doesNotContain("launchConfig");
        assertThat(((List<?>) JsonPath.read(list, "$.data[?(@.id == " + id + ")].launchable")).get(0)).isEqualTo(false);
    }

    @Test
    void servicesAreStartedStoppedAndAFailedOneIsReported() throws Exception {
        login();
        int port = freePort();
        String id = app("一键启动");
        assertThat(code(post("/api/portal/apps/" + id + "/launch/start").header("Authorization", token))).isEqualTo(3010);

        // 必须的服务：静态服务器；可选的服务：立即退出的命令
        save(id, service("web", webServerCommand(port), port, true) + "," + service("extra", "java -version", 0, false));
        String saved = ok(get("/api/portal/apps/" + id + "/launch").header("Authorization", token));
        assertThat(JsonPath.<Integer>read(saved, "$.data.services.length()")).isEqualTo(2);
        assertThat(((List<?>) JsonPath.read(ok(get("/api/portal/apps/enabled").header("Authorization", token)),
                "$.data[?(@.id == " + id + ")].launchable")).get(0)).isEqualTo(true);

        Map<String, Object> first = JsonPath.read(ok(post("/api/portal/apps/" + id + "/launch/start").header("Authorization", token)), "$.data");
        assertThat(first.get("run")).isEqualTo("STARTING");
        Map<String, Object> done = waitUntilIdle(id);
        assertThat(done.get("message")).isEqualTo("服务已全部启动");
        assertThat(done.get("ready")).isEqualTo(true);
        List<Map<String, Object>> services = (List<Map<String, Object>>) done.get("services");
        assertThat(services.get(0).get("state")).isEqualTo("RUNNING");
        assertThat((Object) services.get(0).get("pid")).isNotNull();
        assertThat(services.get(1).get("state")).isEqualTo("FAILED");
        assertThat(((List<?>) services.get(1).get("log")).size()).isGreaterThan(0);

        // 已就绪的服务再次启动时直接跳过
        Map<String, Object> again = waitUntilIdle(id);
        ok(post("/api/portal/apps/" + id + "/launch/start").header("Authorization", token));
        Thread.sleep(600);
        Map<String, Object> third = waitUntilIdle(id);
        assertThat(((List<Map<String, Object>>) third.get("services")).get(0).get("message")).isEqualTo("已在运行");

        // 停止后端口释放，进程不再由门户托管
        Map<String, Object> stopped = JsonPath.read(ok(post("/api/portal/apps/" + id + "/launch/stop").header("Authorization", token)), "$.data");
        assertThat(stopped.get("ready")).isEqualTo(false);
        assertThat((Object) ((List<Map<String, Object>>) stopped.get("services")).get(0).get("pid")).isNull();
        waitPortClosed(port);
        assertThat(again.get("ready")).isEqualTo(true);

        // 空的服务列表表示删除启动方案
        save(id, "");
        assertThat(code(post("/api/portal/apps/" + id + "/launch/start").header("Authorization", token))).isEqualTo(3010);
    }

    @Test
    void aFailedRequiredServiceStopsTheOnesJustStarted() throws Exception {
        login();
        int port = freePort();
        String id = app("启动失败回滚");
        save(id, service("web", webServerCommand(port), port, true) + "," + service("broken", "java -version", 0, true));

        ok(post("/api/portal/apps/" + id + "/launch/start").header("Authorization", token));
        Map<String, Object> done = waitUntilIdle(id);

        assertThat(done.get("ready")).isEqualTo(false);
        assertThat((String) done.get("message")).contains("broken").contains("启动失败");
        List<Map<String, Object>> services = (List<Map<String, Object>>) done.get("services");
        assertThat(services.get(0).get("state")).isEqualTo("FAILED");
        assertThat(services.get(0).get("message")).isEqualTo("启动未完成，已停止");
        waitPortClosed(port);
    }

    private static void waitPortClosed(int port) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            try (var s = new java.net.Socket()) {
                s.connect(new java.net.InetSocketAddress("127.0.0.1", port), 200);
                Thread.sleep(200);
            } catch (java.io.IOException e) {
                return;
            }
        }
        throw new AssertionError("端口 " + port + " 仍被占用");
    }
}
