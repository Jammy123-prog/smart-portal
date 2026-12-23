package com.smartportal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 框架冒烟测试：上下文可启动、鉴权/权限、应用与收藏。
 * 使用独立的内存数据库，不读写开发库 backend/data。
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:portal-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class PortalApplicationTests {

    @Autowired
    private MockMvc mvc;

    private String login() throws Exception {
        return login("admin", "admin123");
    }

    private String login(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return com.jayway.jsonpath.JsonPath.read(body, "$.data.token");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void contextLoads() {
    }

    @Test
    void workbenchRequiresLogin() throws Exception {
        mvc.perform(get("/api/portal/workbench")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminSeesSeedGroupsAndAdminRole() throws Exception {
        String token = login();
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.data.role").value("admin"));
        mvc.perform(get("/api/portal/workbench").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[?(@.code=='ai')].apps[0].name", org.hamcrest.Matchers.hasItem("DeepSeek")));
        mvc.perform(get("/api/model/stats").param("days", "7").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.byDay.length()").value(7));
    }

    @Test
    void normalUserCannotManageApps() throws Exception {
        String admin = login();
        String username = "tester_" + System.currentTimeMillis();
        mvc.perform(post("/api/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"pass123\",\"nickname\":\"测试\"}".formatted(username)))
                .andExpect(jsonPath("$.data.role").value("user"));

        String user = login(username, "pass123");
        mvc.perform(get("/api/portal/apps").header("Authorization", bearer(user))).andExpect(status().isOk());
        mvc.perform(post("/api/portal/apps").header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":1,\"name\":\"x\",\"url\":\"https://x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header("Authorization", bearer(user))).andExpect(status().isForbidden());
    }

    @Test
    void favoritesToggleAndRecent() throws Exception {
        String token = login();
        // 清理历史残留，保证断言不受上次运行影响
        mvc.perform(delete("/api/portal/favorites/1").header("Authorization", bearer(token)));
        mvc.perform(post("/api/portal/favorites/1").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.data.favorite").value(true));
        mvc.perform(get("/api/portal/favorites").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.data[0]").value(1));
        mvc.perform(delete("/api/portal/favorites/1").header("Authorization", bearer(token)))
                .andExpect(status().isOk());

        mvc.perform(post("/api/portal/apps/1/visit").header("Authorization", bearer(token))).andExpect(status().isOk());
        mvc.perform(get("/api/portal/apps/recent").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.data[0].id").value(1));
    }

    @Test
    void exportThenImportIsIdempotent() throws Exception {
        String token = login();
        int cats = com.jayway.jsonpath.JsonPath.read(
                mvc.perform(get("/api/portal/export").header("Authorization", bearer(token))).andReturn()
                        .getResponse().getContentAsString(), "$.data.categories.length()");
        int apps = com.jayway.jsonpath.JsonPath.read(
                mvc.perform(get("/api/portal/export").header("Authorization", bearer(token))).andReturn()
                        .getResponse().getContentAsString(), "$.data.apps.length()");
        mvc.perform(get("/api/portal/export").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.apps[0].categoryCode").exists());
        // 新分类 + 新应用：产生两条新建
        String code = "cat_" + System.currentTimeMillis();
        mvc.perform(post("/api/portal/import").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categories\":[{\"code\":\"" + code + "\",\"name\":\"新分类\"}],"
                                + "\"apps\":[{\"categoryCode\":\"" + code + "\",\"name\":\"新应用\",\"url\":\"https://x\"}]}"))
                .andExpect(jsonPath("$.data.created").value(2));
        mvc.perform(get("/api/portal/export").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.data.categories.length()").value(cats + 1));
    }

    @Test
    void loginIsRateLimitedAfterFailures() throws Exception {
        String user = "nobody_" + System.currentTimeMillis();
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"" + user + "\",\"password\":\"wrong\"}"))
                    .andExpect(jsonPath("$.code").value(1001));
        }
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user + "\",\"password\":\"wrong\"}"))
                .andExpect(jsonPath("$.code").value(1004));
        // 其他用户名不受影响
        login();
    }

    @Test
    void userCanBeDeletedButNotSelfAndNameCanBeReused() throws Exception {
        String admin = login();
        String username = "delme_" + System.currentTimeMillis();
        Long id = ((Number) com.jayway.jsonpath.JsonPath.read(mvc.perform(post("/api/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"pass123\"}".formatted(username)))
                .andReturn().getResponse().getContentAsString(), "$.data.id")).longValue();

        // 不能删除当前登录账号
        Long adminId = ((Number) com.jayway.jsonpath.JsonPath.read(mvc.perform(get("/api/auth/me")
                .header("Authorization", bearer(admin))).andReturn().getResponse().getContentAsString(), "$.data.id")).longValue();
        mvc.perform(delete("/api/users/" + adminId).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value(400));

        mvc.perform(delete("/api/users/" + id).header("Authorization", bearer(admin))).andExpect(jsonPath("$.code").value(0));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"pass123\"}".formatted(username)))
                .andExpect(jsonPath("$.code").value(1001));
        // 删除后同名账号可以重建
        mvc.perform(post("/api/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"pass123\"}".formatted(username)))
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void validationErrorsAreBadRequest() throws Exception {
        String token = login();
        mvc.perform(post("/api/portal/apps").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"url\":\"x\"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg", containsString("分类")));
        mvc.perform(put("/api/auth/profile").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"short\"}"))
                .andExpect(jsonPath("$.code").value(400));
    }

    @Autowired
    com.smartportal.module.model.mapper.ModelProviderMapper providerMapper;
    @Autowired
    com.smartportal.module.model.service.ModelProviderService providerService;

    @Test
    void providerKeyIsEncryptedAndMaskedKeyKeepsOldOne() throws Exception {
        String token = login();
        String code = "cipher_" + System.currentTimeMillis();
        String plain = "sk-test-1234567890abcdef";
        String json = ("{\"code\":\"%s\",\"name\":\"cipher\",\"type\":\"OPENAI_COMPAT\",\"baseUrl\":\"https://api.example.com/v1\","
                + "\"apiKey\":\"%s\",\"modelName\":\"m\"}").formatted(code, plain);
        String body = mvc.perform(post("/api/model/providers").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.apiKey").value("sk-t******"))
                .andReturn().getResponse().getContentAsString();
        Long id = ((Number) com.jayway.jsonpath.JsonPath.read(body, "$.data.id")).longValue();

        // 库中为密文，调用时能解密回原文
        String stored = providerMapper.selectById(id).getApiKey();
        org.assertj.core.api.Assertions.assertThat(stored).startsWith("enc:v1:").doesNotContain(plain);
        org.assertj.core.api.Assertions.assertThat(providerService.resolve(code).getApiKey()).isEqualTo(plain);

        // 再次保存时带回脱敏值，不应覆盖真实密钥
        String update = ("{\"id\":%d,\"code\":\"%s\",\"name\":\"cipher2\",\"type\":\"OPENAI_COMPAT\","
                + "\"baseUrl\":\"https://api.example.com/v1\",\"apiKey\":\"sk-t******\",\"modelName\":\"m\"}").formatted(id, code);
        mvc.perform(post("/api/model/providers").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(update))
                .andExpect(jsonPath("$.code").value(0));
        org.assertj.core.api.Assertions.assertThat(providerMapper.selectById(id).getApiKey()).isEqualTo(stored);
    }

    @Test
    void userSortIsSavedAndCanBeReset() throws Exception {
        String token = login();
        mvc.perform(post("/api/portal/apps/order").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[3,1,2,999999]"))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(get("/api/portal/apps/order").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.data['3']").value(0))
                .andExpect(jsonPath("$.data['1']").value(1))
                .andExpect(jsonPath("$.data['999999']").doesNotExist());

        String apps = mvc.perform(get("/api/portal/apps").header("Authorization", bearer(token)))
                .andReturn().getResponse().getContentAsString();
        int cat = (int) ((net.minidev.json.JSONArray) com.jayway.jsonpath.JsonPath.read(apps, "$.data[?(@.id==3)].categoryId"))
                .get(0);
        mvc.perform(delete("/api/portal/apps/order").param("categoryId", String.valueOf(cat))
                        .header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(get("/api/portal/apps/order").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.data['3']").doesNotExist());
    }

    @Autowired
    com.smartportal.module.portal.service.AppHealthService healthService;

    @Test
    void healthProbeClassifiesUrls() {
        com.smartportal.module.portal.entity.AppDO bad = new com.smartportal.module.portal.entity.AppDO();
        bad.setId(-1L);
        bad.setUrl("javascript:alert(1)");
        org.assertj.core.api.Assertions.assertThat(healthService.probe(bad).state())
                .isEqualTo(com.smartportal.module.portal.service.AppHealthService.UNKNOWN);

        com.smartportal.module.portal.entity.AppDO closed = new com.smartportal.module.portal.entity.AppDO();
        closed.setId(-2L);
        closed.setUrl("http://127.0.0.1:1/"); // 本机无此端口，连接被拒
        com.smartportal.module.portal.service.AppHealthService.Status s = healthService.probe(closed);
        org.assertj.core.api.Assertions.assertThat(s.state())
                .isEqualTo(com.smartportal.module.portal.service.AppHealthService.DOWN);
        org.assertj.core.api.Assertions.assertThat(s.costMs()).isLessThan(8000);
    }

    @Test
    void healthProbeWorksWithServersThatIgnoreHttp2Upgrade() throws Exception {
        // 模拟 Vite 这类开发服务器：普通请求返回 200，带「升级到 HTTP/2」请求头的请求不响应
        try (java.net.ServerSocket server = new java.net.ServerSocket(0, 0, java.net.InetAddress.getLoopbackAddress())) {
            Thread worker = new Thread(() -> {
                while (!server.isClosed()) {
                    try (java.net.Socket s = server.accept()) {
                        s.setSoTimeout(3000);
                        StringBuilder head = new StringBuilder();
                        int b;
                        // 只读请求头部分
                        while ((b = s.getInputStream().read()) >= 0 && head.length() < 8192) {
                            head.append((char) b);
                            if (head.toString().endsWith("\r\n\r\n")) break;
                        }
                        if (head.toString().toLowerCase().contains("upgrade: h2c")) {
                            continue; // 不作任何响应，直接断开
                        }
                        s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
                    } catch (Exception ignored) {
                        // 测试结束时服务端套接字已关闭
                    }
                }
            });
            worker.setDaemon(true);
            worker.start();

            com.smartportal.module.portal.entity.AppDO app = new com.smartportal.module.portal.entity.AppDO();
            app.setId(-3L);
            app.setUrl("http://127.0.0.1:" + server.getLocalPort() + "/");
            com.smartportal.module.portal.service.AppHealthService.Status s = healthService.probe(app);
            org.assertj.core.api.Assertions.assertThat(s.state())
                    .isEqualTo(com.smartportal.module.portal.service.AppHealthService.UP);
            org.assertj.core.api.Assertions.assertThat(s.code()).isEqualTo(200);
        }
    }
}
