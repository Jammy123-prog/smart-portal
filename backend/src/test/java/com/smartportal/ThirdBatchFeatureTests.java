package com.smartportal;

import com.jayway.jsonpath.JsonPath;
import com.smartportal.support.MockModelServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 第三批功能：通知中心与公告、AI 今日简报、待办带入周报、图片提问、个人活跃度。
 * 每个用例使用一个新建的普通用户，互不影响。
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:portal-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class ThirdBatchFeatureTests {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final String PNG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

    static MockModelServer mock;

    @Autowired
    private MockMvc mvc;

    private String admin;
    private String user;
    /** 本用例创建的公告，结束后删除 */
    private final List<Long> noticeIds = new ArrayList<>();
    private final List<Long> appIds = new ArrayList<>();

    @BeforeAll
    static void startMock() throws Exception {
        mock = new MockModelServer();
    }

    @AfterAll
    static void stopMock() {
        mock.close();
    }

    @BeforeEach
    void login() throws Exception {
        admin = "Bearer " + loginAs("admin", "admin123");
        String username = "batch3_" + System.nanoTime();
        mvc.perform(post("/api/users").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"pass123\",\"nickname\":\"第三批\"}"))
                .andExpect(status().isOk());
        user = "Bearer " + loginAs(username, "pass123");
    }

    @AfterEach
    void clean() throws Exception {
        for (Long id : noticeIds) {
            mvc.perform(delete("/api/portal/notices/" + id).header("Authorization", admin));
        }
        for (Long id : appIds) {
            mvc.perform(delete("/api/portal/apps/" + id).header("Authorization", admin));
        }
    }

    private String loginAs(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.data.token");
    }

    private String call(RequestBuilder req) throws Exception {
        MvcResult r = mvc.perform(req).andReturn();
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String ok(RequestBuilder req) throws Exception {
        MvcResult r = mvc.perform(req).andExpect(status().isOk()).andReturn();
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private RequestBuilder postJson(String token, String url, String body) {
        return post(url).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    // ---------- 通知中心与公告 ----------

    @Test
    void noticeIsPublishedToListAndCanBeRead() throws Exception {
        String created = ok(postJson(admin, "/api/portal/notices",
                "{\"title\":\"周报助手上线\",\"content\":\"每周五生成周报\",\"level\":\"success\",\"link\":\"/report\"}"));
        long id = ((Number) JsonPath.read(created, "$.data.id")).longValue();
        noticeIds.add(id);

        // 普通用户不能发布公告；链接不能是脚本地址
        mvc.perform(postJson(user, "/api/portal/notices", "{\"title\":\"x\"}")).andExpect(status().isForbidden());
        assertThat(JsonPath.<Integer>read(call(postJson(admin, "/api/portal/notices",
                "{\"title\":\"x\",\"link\":\"javascript:alert(1)\"}")), "$.code")).isEqualTo(400);

        String feed = ok(get("/api/portal/notifications").header("Authorization", user));
        String item = "$.data.items[?(@.kind=='notice' && @.refId==" + id + ")]";
        assertThat(rows(feed, item)).hasSize(1);
        assertThat(rows(feed, item).get(0).get("read")).isEqualTo(false);
        assertThat(rows(feed, item).get(0).get("link")).isEqualTo("/report");

        // 撤下后不再出现在通知里
        ok(put("/api/portal/notices/" + id + "/status").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":0}"));
        String after = ok(get("/api/portal/notifications").header("Authorization", user));
        assertThat(rows(after, item)).isEmpty();
        String all = ok(get("/api/portal/notices").header("Authorization", admin));
        assertThat(rows(all, "$.data[?(@.id==" + id + ")]").get(0).get("status")).isEqualTo(0);
    }

    @Test
    void unreadNoticesCanBeMarkedRead() throws Exception {
        String created = ok(postJson(admin, "/api/portal/notices", "{\"title\":\"停机维护\",\"content\":\"周日升级\"}"));
        long id = ((Number) JsonPath.read(created, "$.data.id")).longValue();
        noticeIds.add(id);

        ok(postJson(user, "/api/portal/notifications/read-all", "{}"));
        String feed = ok(get("/api/portal/notifications").header("Authorization", user));
        String item = "$.data.items[?(@.kind=='notice' && @.refId==" + id + ")]";
        assertThat(rows(feed, item).get(0).get("read")).isEqualTo(true);
        // 未读数里不再包含公告
        assertThat(rows(feed, "$.data.items[?(@.kind=='notice' && @.read==false)]")).isEmpty();
    }

    @Test
    void unreachableFavoriteShowsUpAsAppAlert() throws Exception {
        String app = ok(postJson(admin, "/api/portal/apps",
                "{\"categoryId\":1,\"name\":\"打不开的应用" + System.nanoTime() + "\",\"url\":\"http://127.0.0.1:9/\"}"));
        long appId = ((Number) JsonPath.read(app, "$.data.id")).longValue();
        appIds.add(appId);
        ok(post("/api/portal/favorites/" + appId).header("Authorization", user));
        ok(postJson(admin, "/api/portal/apps/health/check", "[" + appId + "]"));

        String feed = ok(get("/api/portal/notifications").header("Authorization", user));
        List<String> titles = JsonPath.read(feed, "$.data.items[?(@.kind=='app' && @.refId==" + appId + ")].title");
        assertThat(titles).hasSize(1);
        assertThat(titles.get(0)).contains("无法访问");

        // 取消收藏后不再提醒
        ok(post("/api/portal/favorites/" + appId).header("Authorization", user));
        String after = ok(get("/api/portal/notifications").header("Authorization", user));
        assertThat(rows(after, "$.data.items[?(@.refId==" + appId + ")]")).isEmpty();
    }

    // ---------- AI 今日简报 ----------

    @Test
    void briefingIsGeneratedFromTodaysData() throws Exception {
        String provider = provider("brief-model");
        ok(postJson(user, "/api/portal/todos", "{\"content\":\"写周报\"}"));
        ok(postJson(user, "/api/report/logs",
                "{\"workDate\":\"" + LocalDate.now() + "\",\"content\":\"整理接口文档\"}"));

        String result = ok(postJson(user, "/api/portal/briefing/generate", "{\"providerCode\":\"" + provider + "\"}"));
        assertThat(JsonPath.<String>read(result, "$.data.content")).isEqualTo(MockModelServer.SAMPLE_BRIEFING);
        assertThat(JsonPath.<String>read(result, "$.data.providerCode")).isEqualTo(provider);
        assertThat(mock.lastBody).contains("「今日简报」").contains("写周报").contains("整理接口文档").contains("未完成：写周报");
    }

    @Test
    void briefingWithoutPersonalDataOnlyReportsAlerts() throws Exception {
        String provider = provider("empty-model");
        String body = call(postJson(user, "/api/portal/briefing/generate", "{\"providerCode\":\"" + provider + "\"}"));
        int code = JsonPath.read(body, "$.code");
        // 其他用例可能留下带费用上限的供应商，此时只有“需要留意”部分，仍然可以生成
        if (code == 0) {
            assertThat(mock.lastBody).doesNotContain("【待办】").doesNotContain("【今日工作记录】").contains("【需要留意】");
        } else {
            assertThat(code).isEqualTo(400);
            assertThat(JsonPath.<String>read(body, "$.msg")).contains("暂无可汇总的数据");
        }
    }

    // ---------- 待办带入周报 ----------

    @Test
    void doneTodosCanBeImportedIntoWorkLogsOnce() throws Exception {
        LocalDate today = LocalDate.now();
        String range = "{\"start\":\"" + today.minusDays(6) + "\",\"end\":\"" + today + "\"}";
        long a = todo("完成登录页");
        long b = todo("修复导出问题");

        String done = ok(put("/api/portal/todos/" + a).header("Authorization", user)
                .contentType(MediaType.APPLICATION_JSON).content("{\"done\":1}"));
        assertThat(JsonPath.<String>read(done, "$.data.doneTime")).isNotBlank();
        assertThat(JsonPath.<Integer>read(ok(postJson(user, "/api/report/logs/import-todos", range)), "$.data.imported")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ok(postJson(user, "/api/report/logs/import-todos", range)), "$.data.imported")).isEqualTo(0);

        String logs = ok(get("/api/report/logs").param("start", today.toString()).param("end", today.toString())
                .header("Authorization", user));
        List<Integer> sources = JsonPath.read(logs, "$.data[?(@.content=='完成登录页')].sourceId");
        assertThat(sources).hasSize(1);
        assertThat(sources.get(0).longValue()).isEqualTo(a);

        // 带入后删除的记录不会再次带入
        long logId = ((Number) JsonPath.read(logs, "$.data[0].id")).longValue();
        ok(delete("/api/report/logs/" + logId).header("Authorization", user));
        assertThat(JsonPath.<Integer>read(ok(postJson(user, "/api/report/logs/import-todos", range)), "$.data.imported")).isEqualTo(0);

        // 取消完成后不再属于可带入的范围；另一条完成后可以带入
        String undone = ok(put("/api/portal/todos/" + a).header("Authorization", user)
                .contentType(MediaType.APPLICATION_JSON).content("{\"done\":0}"));
        assertThat(JsonPath.<Object>read(undone, "$.data.doneTime")).isNull();
        ok(put("/api/portal/todos/" + b).header("Authorization", user)
                .contentType(MediaType.APPLICATION_JSON).content("{\"done\":1}"));
        assertThat(JsonPath.<Integer>read(ok(postJson(user, "/api/report/logs/import-todos", range)), "$.data.imported")).isEqualTo(1);
    }

    private long todo(String content) throws Exception {
        String created = ok(postJson(user, "/api/portal/todos", "{\"content\":\"" + content + "\"}"));
        return ((Number) JsonPath.read(created, "$.data.id")).longValue();
    }

    // ---------- 图片提问 ----------

    @Test
    void imageIsSentOnlyToVisionProviders() throws Exception {
        String vision = provider("vision-model", ",\"vision\":1");
        String plain = provider("plain-model");

        String chat = ok(postJson(admin, "/api/model/chat", "{\"providerCode\":\"" + vision
                + "\",\"content\":\"看图\",\"images\":[\"" + PNG + "\"]}"));
        assertThat(JsonPath.<String>read(chat, "$.data.reply.content")).isEqualTo("看图(1)：看图");
        assertThat(mock.lastImageCount).isEqualTo(1);
        assertThat(mock.lastBody).contains("\"type\":\"image_url\"").contains(PNG);

        // 会话里只保存张数标记，不保存图片本身
        String conversations = ok(get("/api/model/conversations").header("Authorization", admin));
        long convId = ((Number) JsonPath.read(conversations, "$.data[0].id")).longValue();
        String history = ok(get("/api/model/conversations/" + convId).header("Authorization", admin));
        assertThat(JsonPath.<String>read(history, "$.data.messages[0].content")).isEqualTo("看图\n\n[图片 ×1]");

        String refused = call(postJson(admin, "/api/model/chat", "{\"providerCode\":\"" + plain
                + "\",\"content\":\"看图\",\"images\":[\"" + PNG + "\"]}"));
        assertThat(JsonPath.<Integer>read(refused, "$.code")).isEqualTo(3013);

        String invalid = call(postJson(admin, "/api/model/chat", "{\"providerCode\":\"" + vision
                + "\",\"content\":\"看图\",\"images\":[\"data:image/svg+xml,<svg onload=alert(1)>\"]}"));
        assertThat(JsonPath.<Integer>read(invalid, "$.code")).isEqualTo(400);
    }

    // ---------- 个人活跃度 ----------

    @Test
    void activityCountsAppVisitsByDay() throws Exception {
        String apps = ok(get("/api/portal/apps/enabled").header("Authorization", user));
        long appId = ((Number) JsonPath.read(apps, "$.data[0].id")).longValue();
        ok(post("/api/portal/apps/" + appId + "/visit").header("Authorization", user));
        ok(post("/api/portal/apps/" + appId + "/visit").header("Authorization", user));

        String activity = ok(get("/api/portal/activity").param("weeks", "2").header("Authorization", user));
        assertThat(JsonPath.<Integer>read(activity, "$.data.weeks")).isEqualTo(2);
        // 从两周前的周一开始，到今天为止
        LocalDate start = LocalDate.parse(JsonPath.read(activity, "$.data.startDate"), DATE);
        assertThat(start.getDayOfWeek().getValue()).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(activity, "$.data.days.length()"))
                .isEqualTo((int) (LocalDate.now().toEpochDay() - start.toEpochDay()) + 1);
        assertThat(JsonPath.<Integer>read(activity, "$.data.total")).isGreaterThanOrEqualTo(2);
        String today = LocalDate.now().format(DATE);
        assertThat(rows(activity, "$.data.days[?(@.date=='" + today + "')]").get(0).get("opens")).isEqualTo(2);
    }

    /** 按条件过滤出的对象列表 */
    private static List<Map<String, Object>> rows(String json, String path) {
        return JsonPath.read(json, path);
    }

    /** 新建一个指向本地模拟服务的供应商，返回 code */
    private String provider(String model) {
        return provider(model, null);
    }

    private String provider(String model, String extra) {
        String code = "b3_" + System.nanoTime();
        try {
            ok(postJson(admin, "/api/model/providers", "{\"code\":\"" + code + "\",\"name\":\"第三批-" + model
                    + "\",\"type\":\"OPENAI_COMPAT\",\"baseUrl\":\"" + mock.baseUrl + "\",\"apiKey\":\"sk-test\",\"modelName\":\""
                    + model + "\"" + (extra == null ? "" : extra) + "}"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return code;
    }
}
