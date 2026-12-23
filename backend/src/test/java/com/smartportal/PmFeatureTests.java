package com.smartportal;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 项目管理助手：项目与明细的记录、列表汇总、总览、导出、级联删除，以及内置的站内应用 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:portal-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class PmFeatureTests {

    @Autowired
    private MockMvc mvc;

    private String token;

    @BeforeEach
    void login() throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        token = "Bearer " + JsonPath.read(body, "$.data.token");
    }

    /** 清空这个账号的全部项目（明细随之删除），避免影响其他用例 */
    @AfterEach
    void clean() throws Exception {
        for (Integer id : JsonPath.<List<Integer>>read(call(get("/api/pm/projects").header("Authorization", token)), "$.data[*].project.id")) {
            call(delete("/api/pm/projects/" + id).header("Authorization", token));
        }
    }

    private String call(RequestBuilder req) throws Exception {
        MvcResult r = mvc.perform(req).andExpect(status().isOk()).andReturn();
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String postJson(String url, String body) throws Exception {
        return call(post(url).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String putJson(String url, String body) throws Exception {
        return call(put(url).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long addProject(String name, String status, String due, String leader) throws Exception {
        String dueField = due == null ? "" : ",\"dueDate\":\"" + due + "\"";
        String body = postJson("/api/pm/projects", "{\"name\":\"" + name + "\",\"status\":\"" + status + "\"" + dueField
                + ",\"leader\":\"" + leader + "\",\"progress\":20}");
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    @Test
    void projectCrudAndValidation() throws Exception {
        long id = addProject("数据中台", "active", "2026-06-30", "王总");
        String list = call(get("/api/pm/projects").header("Authorization", token));
        assertThat(JsonPath.<Integer>read(list, "$.data.length()")).isEqualTo(1);
        assertThat(JsonPath.<String>read(list, "$.data[0].project.name")).isEqualTo("数据中台");
        assertThat(JsonPath.<String>read(list, "$.data[0].project.leader")).isEqualTo("王总");
        assertThat(JsonPath.<Integer>read(list, "$.data[0].project.progress")).isEqualTo(20);

        // 修改：可以清空到期日期和审批领导；未知的优先级归为普通
        putJson("/api/pm/projects/" + id, "{\"name\":\"数据中台二期\",\"priority\":\"urgent\"}");
        list = call(get("/api/pm/projects").header("Authorization", token));
        assertThat(JsonPath.<String>read(list, "$.data[0].project.name")).isEqualTo("数据中台二期");
        assertThat(JsonPath.<String>read(list, "$.data[0].project.priority")).isEqualTo("normal");
        assertThat(JsonPath.<String>read(list, "$.data[0].project.dueDate")).isNull();
        assertThat(JsonPath.<String>read(list, "$.data[0].project.status")).isEqualTo("active");

        // 按名称搜索
        assertThat(JsonPath.<Integer>read(call(get("/api/pm/projects").param("keyword", "二期").header("Authorization", token)),
                "$.data.length()")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(call(get("/api/pm/projects").param("keyword", "不存在").header("Authorization", token)),
                "$.data.length()")).isZero();

        call(delete("/api/pm/projects/" + id).header("Authorization", token));
        assertThat(JsonPath.<Integer>read(call(get("/api/pm/projects").header("Authorization", token)), "$.data.length()")).isZero();

        mvc.perform(post("/api/pm/projects").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" \"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("请填写项目名称"));
        mvc.perform(post("/api/pm/projects").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试\",\"startDate\":\"2026-06-10\",\"dueDate\":\"2026-06-01\"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("到期日期不能早于开始日期"));
        mvc.perform(post("/api/pm/projects").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试\",\"progress\":120}"))
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void listSummarizesOpenItemsAndDueFlags() throws Exception {
        LocalDate today = LocalDate.now();
        String overdue = today.minusDays(3).toString();
        String soon = today.plusDays(5).toString();
        String later = today.plusDays(40).toString();

        long a = addProject("项目甲", "active", soon, "李总");
        postJson("/api/pm/projects/" + a + "/milestones", "{\"title\":\"需求评审\",\"status\":\"done\"}");
        postJson("/api/pm/projects/" + a + "/milestones", "{\"title\":\"上线\",\"dueDate\":\"" + later + "\"}");
        postJson("/api/pm/projects/" + a + "/blockers", "{\"title\":\"测试环境未就绪\",\"owner\":\"张工\"}");
        postJson("/api/pm/projects/" + a + "/blockers", "{\"title\":\"旧卡点\",\"status\":\"resolved\"}");
        postJson("/api/pm/projects/" + a + "/resources", "{\"name\":\"后端开发\",\"amount\":\"2 人\"}");
        postJson("/api/pm/projects/" + a + "/approvals", "{\"title\":\"采购申请\"}");

        long b = addProject("项目乙", "active", overdue, "赵总");
        long c = addProject("项目丙", "done", overdue, "孙总");

        String list = call(get("/api/pm/projects").header("Authorization", token));
        int ia = index(list, a);
        assertThat(JsonPath.<Integer>read(list, "$.data[" + ia + "].milestoneTotal")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(list, "$.data[" + ia + "].milestoneDone")).isEqualTo(1);
        assertThat(JsonPath.<String>read(list, "$.data[" + ia + "].nextMilestone")).isEqualTo("上线");
        assertThat(JsonPath.<Integer>read(list, "$.data[" + ia + "].openBlockers")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(list, "$.data[" + ia + "].pendingResources")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(list, "$.data[" + ia + "].pendingApprovals")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(list, "$.data[" + ia + "].dueSoon")).isTrue();
        assertThat(JsonPath.<Boolean>read(list, "$.data[" + ia + "].overdue")).isFalse();

        assertThat(JsonPath.<Boolean>read(list, "$.data[" + index(list, b) + "].overdue")).isTrue();
        // 已完成的项目不再算逾期
        assertThat(JsonPath.<Boolean>read(list, "$.data[" + index(list, c) + "].overdue")).isFalse();
        assertThat(JsonPath.<Boolean>read(list, "$.data[" + index(list, c) + "].dueSoon")).isFalse();

        // 按状态筛选
        String onlyDone = call(get("/api/pm/projects").param("status", "done").header("Authorization", token));
        assertThat(JsonPath.<List<String>>read(onlyDone, "$.data[*].project.name")).containsExactly("项目丙");

        // 详情包含全部明细；审批未指定领导时沿用项目的审批领导
        String detail = call(get("/api/pm/projects/" + a).header("Authorization", token));
        assertThat(JsonPath.<Integer>read(detail, "$.data.milestones.length()")).isEqualTo(2);
        assertThat(JsonPath.<String>read(detail, "$.data.approvals[0].approver")).isEqualTo("李总");
        assertThat(JsonPath.<List<String>>read(detail, "$.data.blockers[*].status")).containsExactlyInAnyOrder("open", "resolved");
    }

    private static int index(String listJson, long id) {
        List<?> ids = JsonPath.read(listJson, "$.data[*].project.id");
        return ids.stream().map(x -> ((Number) x).longValue()).toList().indexOf(id);
    }

    @Test
    void logUpdatesProgressAndChildrenCanBeEditedAndDeleted() throws Exception {
        long id = addProject("记录验证", "active", null, "周总");
        String base = "/api/pm/projects/" + id;

        // 进展记录：填写进度时同步项目进度
        String log = postJson(base + "/logs", "{\"content\":\"完成接口开发\",\"workDate\":\"2026-05-04\",\"progress\":60}");
        long logId = ((Number) JsonPath.read(log, "$.data.id")).longValue();
        assertThat(JsonPath.<Integer>read(call(get(base).header("Authorization", token)), "$.data.logs.length()")).isEqualTo(1);
        String list = call(get("/api/pm/projects").header("Authorization", token));
        assertThat(JsonPath.<Integer>read(list, "$.data[0].project.progress")).isEqualTo(60);
        // 修改进展
        putJson(base + "/logs/" + logId, "{\"content\":\"完成接口联调\",\"progress\":70}");
        assertThat(JsonPath.<String>read(call(get(base).header("Authorization", token)), "$.data.logs[0].content"))
                .isEqualTo("完成接口联调");
        call(delete(base + "/logs/" + logId).header("Authorization", token));
        assertThat(JsonPath.<Integer>read(call(get(base).header("Authorization", token)), "$.data.logs.length()")).isZero();

        // 节点：改为已完成后记录完成日期，改回未完成后清空
        String m = postJson(base + "/milestones", "{\"title\":\"验收\"}");
        long mid = ((Number) JsonPath.read(m, "$.data.id")).longValue();
        putJson(base + "/milestones/" + mid, "{\"title\":\"验收\",\"status\":\"done\"}");
        assertThat(JsonPath.<String>read(call(get(base).header("Authorization", token)), "$.data.milestones[0].doneDate"))
                .isEqualTo(today());
        putJson(base + "/milestones/" + mid, "{\"title\":\"验收\"}");
        assertThat(JsonPath.<String>read(call(get(base).header("Authorization", token)), "$.data.milestones[0].doneDate")).isNull();
        call(delete(base + "/milestones/" + mid).header("Authorization", token));

        // 卡点：解决时记录解决日期和办法
        String b = postJson(base + "/blockers", "{\"title\":\"预算未批\",\"raisedDate\":\"2026-05-01\"}");
        long bid = ((Number) JsonPath.read(b, "$.data.id")).longValue();
        putJson(base + "/blockers/" + bid, "{\"title\":\"预算未批\",\"raisedDate\":\"2026-05-01\",\"status\":\"resolved\",\"resolution\":\"已追加预算\"}");
        String detail = call(get(base).header("Authorization", token));
        assertThat(JsonPath.<String>read(detail, "$.data.blockers[0].status")).isEqualTo("resolved");
        assertThat(JsonPath.<String>read(detail, "$.data.blockers[0].resolution")).isEqualTo("已追加预算");
        assertThat(JsonPath.<String>read(detail, "$.data.blockers[0].resolvedDate")).isEqualTo(today());
        call(delete(base + "/blockers/" + bid).header("Authorization", token));

        // 资源：标记为已到位
        String r = postJson(base + "/resources", "{\"name\":\"测试环境\",\"amount\":\"1 套\"}");
        long rid = ((Number) JsonPath.read(r, "$.data.id")).longValue();
        putJson(base + "/resources/" + rid, "{\"name\":\"测试环境\",\"amount\":\"1 套\",\"status\":\"ready\"}");
        assertThat(JsonPath.<String>read(call(get(base).header("Authorization", token)), "$.data.resources[0].status"))
                .isEqualTo("ready");
        call(delete(base + "/resources/" + rid).header("Authorization", token));

        // 审批：驳回时记录结果日期
        String ap = postJson(base + "/approvals", "{\"title\":\"合同用印\",\"approver\":\"钱总\"}");
        long aid = ((Number) JsonPath.read(ap, "$.data.id")).longValue();
        putJson(base + "/approvals/" + aid, "{\"title\":\"合同用印\",\"approver\":\"钱总\",\"status\":\"rejected\"}");
        String aDetail = call(get(base).header("Authorization", token));
        assertThat(JsonPath.<String>read(aDetail, "$.data.approvals[0].status")).isEqualTo("rejected");
        assertThat(JsonPath.<String>read(aDetail, "$.data.approvals[0].resultDate")).isEqualTo(today());
        assertThat(JsonPath.<String>read(aDetail, "$.data.approvals[0].approver")).isEqualTo("钱总");
        call(delete(base + "/approvals/" + aid).header("Authorization", token));

        // 缺少必填内容会被拒绝
        mvc.perform(post(base + "/logs").header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content("{\"progress\":10}"))
                .andExpect(jsonPath("$.code").value(400));
        mvc.perform(post(base + "/blockers").header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\" \"}"))
                .andExpect(jsonPath("$.code").value(400));
    }

    private static String today() {
        return LocalDate.now().toString();
    }

    @Test
    void childOfAnotherProjectIsRejectedAndDeleteCascades() throws Exception {
        long a = addProject("项目一", "active", null, "");
        long b = addProject("项目二", "active", null, "");
        String other = postJson("/api/pm/projects/" + b + "/blockers", "{\"title\":\"属于项目二\"}");
        long cid = ((Number) JsonPath.read(other, "$.data.id")).longValue();
        // 用项目一的编号去改、删项目二的明细，都会提示不存在
        mvc.perform(put("/api/pm/projects/" + a + "/blockers/" + cid).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"越权修改\"}"))
                .andExpect(jsonPath("$.code").value(404));
        mvc.perform(delete("/api/pm/projects/" + a + "/blockers/" + cid).header("Authorization", token))
                .andExpect(jsonPath("$.code").value(404));
        assertThat(JsonPath.<Integer>read(call(get("/api/pm/projects/" + b).header("Authorization", token)), "$.data.blockers.length()"))
                .isEqualTo(1);

        // 删除项目时明细一并删除
        postJson("/api/pm/projects/" + a + "/logs", "{\"content\":\"进展\"}");
        postJson("/api/pm/projects/" + a + "/approvals", "{\"title\":\"审批\"}");
        call(delete("/api/pm/projects/" + a).header("Authorization", token));
        mvc.perform(get("/api/pm/projects/" + a).header("Authorization", token)).andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void overviewCountsAndAgenda() throws Exception {
        LocalDate today = LocalDate.now();
        long a = addProject("议程项目", "active", today.plusDays(3).toString(), "吴总");
        postJson("/api/pm/projects/" + a + "/milestones", "{\"title\":\"评审\",\"dueDate\":\"" + today.plusDays(10) + "\"}");
        postJson("/api/pm/projects/" + a + "/milestones", "{\"title\":\"终验\",\"dueDate\":\"" + today.plusDays(50) + "\"}");
        postJson("/api/pm/projects/" + a + "/approvals", "{\"title\":\"立项审批\"}");
        postJson("/api/pm/projects/" + a + "/blockers", "{\"title\":\"卡点一\"}");
        addProject("逾期项目", "active", today.minusDays(10).toString(), "");
        addProject("暂停项目", "paused", null, "");
        addProject("完成项目", "done", null, "");
        addProject("终止项目", "closed", null, "");

        String ov = call(get("/api/pm/overview").header("Authorization", token));
        assertThat(JsonPath.<Integer>read(ov, "$.data.total")).isEqualTo(5);
        assertThat(JsonPath.<Integer>read(ov, "$.data.active")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(ov, "$.data.paused")).isEqualTo(1);
        // 已完成与已终止分开统计
        assertThat(JsonPath.<Integer>read(ov, "$.data.done")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ov, "$.data.overdue")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ov, "$.data.dueSoon")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ov, "$.data.blocked")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ov, "$.data.awaitingApproval")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ov, "$.data.milestoneOpen")).isEqualTo(2);
        // 议程：已过期的在前；50 天后的节点不在议程里
        List<String> agenda = JsonPath.read(ov, "$.data.agenda[*].text");
        assertThat(agenda).hasSize(5);
        assertThat(agenda.get(0)).isEqualTo("项目到期：逾期项目");
        assertThat(agenda).noneMatch(t -> t.contains("终验"));
    }

    @Test
    void exportCsvAndBuiltInApp() throws Exception {
        long id = addProject("导出项目", "active", "2026-07-01", "郑总");
        postJson("/api/pm/projects/" + id + "/blockers", "{\"title\":\"卡点\"}");
        MvcResult r = mvc.perform(get("/api/pm/export").header("Authorization", token))
                .andExpect(status().isOk())
                .andReturn();
        String text = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(text).startsWith("\uFEFF项目名称,状态,优先级,进度,开始日期,到期日期,审批领导,节点,未解决卡点,未到位资源,审批中,项目简介");
        assertThat(text).contains("\"导出项目\",\"进行中\",\"普通\",20,\"\",\"2026-07-01\",\"郑总\",\"0/0\",1,0,0");
        assertThat(r.getResponse().getHeader("Content-Disposition")).contains("filename*=UTF-8''");

        String apps = call(get("/api/portal/apps/enabled").header("Authorization", token));
        List<?> app = JsonPath.read(apps, "$.data[?(@.name=='项目管理助手')]");
        assertThat(app).hasSize(1);
        assertThat(JsonPath.<String>read(app.get(0), "$.url")).isEqualTo("/projects");
        assertThat(JsonPath.<String>read(app.get(0), "$.openMode")).isEqualTo("INTERNAL");
    }
}
