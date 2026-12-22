package com.smartportal;

import com.jayway.jsonpath.JsonPath;
import com.smartportal.support.MockModelServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 第五轮功能：故障降级、模型对比、费用与配额、智能体、小组件、自然语言指令 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:portal-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class ModelFeatureTests {

    static MockModelServer mock;

    @Autowired
    private MockMvc mvc;

    private String token;

    @BeforeAll
    static void startMock() throws Exception {
        mock = new MockModelServer();
    }

    @AfterAll
    static void stopMock() {
        mock.close();
    }

    private void login() throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        token = "Bearer " + JsonPath.read(body, "$.data.token");
    }

    private String call(org.springframework.test.web.servlet.RequestBuilder req) throws Exception {
        return mvc.perform(req).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** 新建一个指向本地模拟服务的供应商，返回 {id, code} */
    private String[] provider(String model, String extra) throws Exception {
        String code = "t_" + System.nanoTime();
        String json = call(post("/api/model/providers").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\",\"name\":\"测试-" + model + "\",\"type\":\"OPENAI_COMPAT\","
                        + "\"baseUrl\":\"" + mock.baseUrl + "\",\"apiKey\":\"sk-test\",\"modelName\":\"" + model + "\""
                        + (extra == null ? "" : "," + extra) + "}"));
        return new String[]{String.valueOf(((Number) JsonPath.read(json, "$.data.id")).longValue()), code};
    }

    private String chat(String bodyJson) throws Exception {
        return call(post("/api/model/chat").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(bodyJson));
    }

    private String stream(String bodyJson) throws Exception {
        MvcResult r = mvc.perform(post("/api/model/chat/stream").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(bodyJson)).andReturn();
        r.getAsyncResult(15_000);
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void primaryFailingSwitchesToBackupAndLogsBoth() throws Exception {
        login();
        String[] ok = provider("ok", "\"inputPrice\":0.5,\"outputPrice\":2");
        String[] bad = provider("boom", "\"fallbackId\":" + ok[0]);

        String body = chat("{\"providerCode\":\"" + bad[1] + "\",\"content\":\"hello\"}");
        assertThat(JsonPath.<String>read(body, "$.data.reply.content")).isEqualTo("echo:hello");
        assertThat(JsonPath.<Boolean>read(body, "$.data.switched")).isTrue();
        assertThat(JsonPath.<String>read(body, "$.data.usedProviderCode")).isEqualTo(ok[1]);

        // 流式：先输出 reset 再给备用模型的结果
        String sse = stream("{\"providerCode\":\"" + bad[1] + "\",\"content\":\"stream please\"}");
        assertThat(sse).contains("\"type\":\"reset\"").contains("echo:stream please").contains("\"switched\":true");

        // 备用模型也失败时返回错误
        String[] both = provider("boom", "\"fallbackId\":" + bad[0]);
        mvc.perform(post("/api/model/chat").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"providerCode\":\"" + both[1] + "\",\"content\":\"x\"}"))
                .andExpect(jsonPath("$.code").value(3004));
    }

    @Test
    void timeoutOnPrimaryTriggersBackup() throws Exception {
        login();
        String[] ok = provider("ok", null);
        String[] slow = provider("slow", "\"timeoutSeconds\":1,\"fallbackId\":" + ok[0]);
        long start = System.currentTimeMillis();
        String body = chat("{\"providerCode\":\"" + slow[1] + "\",\"content\":\"fast\"}");
        assertThat(JsonPath.<Boolean>read(body, "$.data.switched")).isTrue();
        assertThat(System.currentTimeMillis() - start).isLessThan(2800);
    }

    @Test
    void compareReturnsOneResultPerModel() throws Exception {
        login();
        String[] ok = provider("ok", null);
        String[] bad = provider("boom", null);
        String body = call(post("/api/model/chat/compare").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"providerCodes\":[\"" + bad[1] + "\",\"" + ok[1] + "\"],\"content\":\"compare me\"}"));
        assertThat(JsonPath.<Integer>read(body, "$.data.results.length()")).isEqualTo(2);
        assertThat(JsonPath.<Boolean>read(body, "$.data.results[0].ok")).isFalse();
        assertThat(JsonPath.<String>read(body, "$.data.results[0].error")).contains("500");
        assertThat(JsonPath.<Boolean>read(body, "$.data.results[1].ok")).isTrue();
        assertThat(JsonPath.<String>read(body, "$.data.results[1].content")).isEqualTo("echo:compare me");

        // 少于 2 个模型时提示参数错误
        mvc.perform(post("/api/model/chat/compare").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"providerCodes\":[\"" + ok[1] + "\"],\"content\":\"x\"}"))
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void quotaBlocksOrWarnsPerProviderSetting() throws Exception {
        login();
        String[] block = provider("ok", "\"inputPrice\":1,\"dailyLimit\":0.001,\"limitAction\":\"BLOCK\"");
        chat("{\"providerCode\":\"" + block[1] + "\",\"content\":\"first\"}");   // 12 * 1 / 1000 = 0.012 元，已超上限
        mvc.perform(post("/api/model/chat").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"providerCode\":\"" + block[1] + "\",\"content\":\"second\"}"))
                .andExpect(jsonPath("$.code").value(3005));

        String[] warn = provider("ok", "\"inputPrice\":1,\"dailyLimit\":0.001,\"limitAction\":\"WARN\"");
        chat("{\"providerCode\":\"" + warn[1] + "\",\"content\":\"still allowed\"}");

        String alerts = call(get("/api/model/quota/alerts").header("Authorization", token));
        // 一次调用 0.012 元，是上限 0.001 元的 12 倍
        assertThat(((Number) ((net.minidev.json.JSONArray) JsonPath.read(alerts, "$.data[?(@.code=='" + block[1] + "')].percent")).get(0)).intValue()).isEqualTo(1200);
        assertThat((Boolean) ((net.minidev.json.JSONArray) JsonPath.read(alerts, "$.data[?(@.code=='" + block[1] + "')].blocked")).get(0)).isTrue();
        assertThat((Boolean) ((net.minidev.json.JSONArray) JsonPath.read(alerts, "$.data[?(@.code=='" + warn[1] + "')].blocked")).get(0)).isFalse();

        // 费用写入调用日志并体现在统计中
        String stats = call(get("/api/model/stats").header("Authorization", token));
        assertThat(((Number) JsonPath.read(stats, "$.data.overview.cost")).doubleValue()).isGreaterThan(0.01);
    }

    @Test
    void agentCarriesPromptAndModelAndMustBeEnabled() throws Exception {
        login();
        String[] ok = provider("ok", null);
        String saved = call(post("/api/model/agents").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"测试智能体\",\"iconBg\":\"#112233\",\"systemPrompt\":\"你是测试员\","
                        + "\"providerCode\":\"" + ok[1] + "\"}"));
        long agentId = ((Number) JsonPath.read(saved, "$.data.id")).longValue();

        String body = chat("{\"agentId\":" + agentId + ",\"content\":\"who are you\"}");
        assertThat(JsonPath.<String>read(body, "$.data.reply.content")).isEqualTo("S|echo:who are you");
        assertThat(((Number) JsonPath.read(body, "$.data.agentId")).longValue()).isEqualTo(agentId);
        long convId = ((Number) JsonPath.read(body, "$.data.conversationId")).longValue();
        assertThat(((Number) JsonPath.read(call(get("/api/model/conversations/" + convId).header("Authorization", token)),
                "$.data.agentId")).longValue()).isEqualTo(agentId);

        // 所有用户都能看到启用中的智能体；停用后不能再对话
        assertThat(JsonPath.<Integer>read(call(get("/api/model/agents").header("Authorization", token)),
                "$.data.length()")).isGreaterThanOrEqualTo(5);
        call(post("/api/model/agents").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":" + agentId + ",\"name\":\"测试智能体\",\"systemPrompt\":\"你是测试员\",\"status\":0}"));
        mvc.perform(post("/api/model/chat").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agentId\":" + agentId + ",\"content\":\"x\"}"))
                .andExpect(jsonPath("$.code").value(3006));
    }

    @Test
    void widgetsDefaultThenCustomize() throws Exception {
        login();
        String list = call(get("/api/portal/widgets").header("Authorization", token));
        assertThat(JsonPath.<String>read(list, "$.data[0].type")).isEqualTo("todo");
        assertThat(JsonPath.<String>read(list, "$.data[1].type")).isEqualTo("usage");

        String saved = call(put("/api/portal/widgets").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"type\":\"note\",\"config\":{\"content\":\"hello note\"}},{\"type\":\"todo\"}]"));
        long noteId = ((Number) JsonPath.read(saved, "$.data[0].id")).longValue();
        assertThat(JsonPath.<String>read(saved, "$.data[0].config.content")).isEqualTo("hello note");

        call(put("/api/portal/widgets/" + noteId + "/config").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"updated\"}"));
        assertThat(JsonPath.<String>read(call(get("/api/portal/widgets").header("Authorization", token)),
                "$.data[0].config.content")).isEqualTo("updated");

        mvc.perform(put("/api/portal/widgets").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"type\":\"unknown\"}]"))
                .andExpect(jsonPath("$.code").value(400));

        // 全部移除后保持为空，不会再自动放回默认小组件
        call(put("/api/portal/widgets").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("[]"));
        assertThat(JsonPath.<Integer>read(call(get("/api/portal/widgets").header("Authorization", token)),
                "$.data.length()")).isZero();
    }

    @Test
    void todosCanBeAddedToggledAndCleared() throws Exception {
        login();
        String added = call(post("/api/portal/todos").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"写周报\"}"));
        long id = ((Number) JsonPath.read(added, "$.data.id")).longValue();
        call(put("/api/portal/todos/" + id).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"done\":1}"));
        assertThat(((Number) ((net.minidev.json.JSONArray) JsonPath.read(call(get("/api/portal/todos").header("Authorization", token)),
                "$.data[?(@.id==" + id + ")].done")).get(0)).intValue()).isEqualTo(1);
        assertThat(((Number) JsonPath.read(call(delete("/api/portal/todos/done").header("Authorization", token)),
                "$.data.cleared")).intValue()).isEqualTo(1);

        mvc.perform(post("/api/portal/todos").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"  \"}"))
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void commandsResolveLocallyWithoutModel() throws Exception {
        login();
        // 把默认模型指向一个必定失败的本地模拟服务，避免测试访问外网
        provider("boom", "\"isDefault\":1");

        String open = call(post("/api/model/command").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"打开 GitLab\"}"));
        assertThat(JsonPath.<String>read(open, "$.data.action.kind")).isEqualTo("open_app");

        String page = call(post("/api/model/command").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"进入数据看板\"}"));
        assertThat(JsonPath.<String>read(page, "$.data.action.kind")).isEqualTo("go");
        assertThat(JsonPath.<String>read(page, "$.data.action.route")).isEqualTo("/dashboard");

        call(post("/api/model/command").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"新增待办：买牛奶\"}"));
        assertThat(call(get("/api/portal/todos").header("Authorization", token))).contains("买牛奶");

        String search = call(post("/api/model/command").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"搜索知识库\"}"));
        assertThat(JsonPath.<String>read(search, "$.data.action.kind")).isEqualTo("search");

        // 没有可用模型时，无法识别的话退化为“带去 AI 助手”
        String chat = call(post("/api/model/command").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"今天天气怎么样\"}"));
        assertThat(JsonPath.<String>read(chat, "$.data.action.kind")).isEqualTo("chat");
        assertThat(JsonPath.<String>read(chat, "$.data.action.prompt")).isEqualTo("今天天气怎么样");
    }
}
