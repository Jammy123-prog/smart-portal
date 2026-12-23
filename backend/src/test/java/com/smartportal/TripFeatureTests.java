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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 出差助手：记录出差、按时间段统计、重叠提醒、导出，以及内置的站内应用 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:portal-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class TripFeatureTests {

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

    /** 清空这个账号的全部出差记录，避免影响其他用例 */
    @AfterEach
    void clean() throws Exception {
        for (Integer id : JsonPath.<List<Integer>>read(call(get("/api/trip/list").header("Authorization", token)), "$.data[*].id")) {
            call(delete("/api/trip/" + id).header("Authorization", token));
        }
    }

    private String call(RequestBuilder req) throws Exception {
        MvcResult r = mvc.perform(req).andExpect(status().isOk()).andReturn();
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private long add(String start, String end, String destination) throws Exception {
        String body = call(post("/api/trip").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"" + start + "\",\"endDate\":\"" + end + "\",\"destination\":\"" + destination
                        + "\",\"purpose\":\"现场支持\",\"type\":\"visit\"}"));
        return ((Number) JsonPath.read(body, "$.data.trip.id")).longValue();
    }

    @Test
    void addUpdateAndDeleteTrip() throws Exception {
        String withRemark = call(post("/api/trip").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-03-02\",\"endDate\":\"2026-03-04\",\"destination\":\"杭州\",\"purpose\":\"现场支持\",\"type\":\"visit\",\"remark\":\"同行小李\"}"));
        long id = ((Number) JsonPath.read(withRemark, "$.data.trip.id")).longValue();
        assertThat(JsonPath.<String>read(withRemark, "$.data.trip.remark")).isEqualTo("同行小李");
        String listJson = call(get("/api/trip/list").header("Authorization", token));
        assertThat(JsonPath.<String>read(listJson, "$.data[0].destination")).isEqualTo("杭州");
        assertThat(JsonPath.<String>read(listJson, "$.data[0].purpose")).isEqualTo("现场支持");
        assertThat(JsonPath.<String>read(listJson, "$.data[0].type")).isEqualTo("visit");

        // 修改：起止日期、地点、类型都更新，未知的类型归为其他
        call(put("/api/trip/" + id).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-03-02\",\"endDate\":\"2026-03-06\",\"destination\":\"苏州\",\"purpose\":\"验收\",\"type\":\"unknown\"}"));
        listJson = call(get("/api/trip/list").header("Authorization", token));
        assertThat(JsonPath.<String>read(listJson, "$.data[0].endDate")).isEqualTo("2026-03-06");
        assertThat(JsonPath.<String>read(listJson, "$.data[0].destination")).isEqualTo("苏州");
        assertThat(JsonPath.<String>read(listJson, "$.data[0].type")).isEqualTo("other");
        // 修改时不再带备注，原备注会被清空
        assertThat(JsonPath.<String>read(listJson, "$.data[0].remark")).isNull();

        call(delete("/api/trip/" + id).header("Authorization", token));
        assertThat(JsonPath.<Integer>read(call(get("/api/trip/list").header("Authorization", token)), "$.data.length()"))
                .isZero();
        // 再修改或删除同一条记录会提示不存在
        mvc.perform(put("/api/trip/" + id).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2026-03-02\",\"endDate\":\"2026-03-04\",\"destination\":\"杭州\",\"purpose\":\"验收\"}"))
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void invalidDatesAndBlankFieldsAreRejected() throws Exception {
        // 返回日期早于出发日期
        mvc.perform(post("/api/trip").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2026-03-05\",\"endDate\":\"2026-03-02\",\"destination\":\"杭州\",\"purpose\":\"验收\"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("返回日期不能早于出发日期"));
        // 缺少地点
        mvc.perform(post("/api/trip").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2026-03-02\",\"endDate\":\"2026-03-04\",\"destination\":\" \",\"purpose\":\"验收\"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("请填写出差地点"));
        // 缺少日期
        mvc.perform(post("/api/trip").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2026-03-02\",\"destination\":\"杭州\",\"purpose\":\"验收\"}"))
                .andExpect(jsonPath("$.code").value(400));
        // 统计时只给了一个日期
        mvc.perform(get("/api/trip/stats").param("start", "2026-01-01").header("Authorization", token))
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void statsClipTripsToTheRangeAndCountWorkdays() throws Exception {
        // 周一至周三：3 天都是工作日；周六至周一：3 天中 1 个工作日
        add("2026-01-05", "2026-01-07", "北京");
        add("2026-01-10", "2026-01-12", "上海");
        // 跨年的出差，在一月份的统计里只算 1 月 1 日、2 日两天
        add("2025-12-30", "2026-01-02", "武汉");

        String stats = call(get("/api/trip/stats").param("start", "2026-01-01").param("end", "2026-01-31")
                .header("Authorization", token));
        assertThat(JsonPath.<Integer>read(stats, "$.data.tripCount")).isEqualTo(3);
        assertThat(JsonPath.<Integer>read(stats, "$.data.days")).isEqualTo(8);
        assertThat(JsonPath.<Integer>read(stats, "$.data.workdays")).isEqualTo(6);
        assertThat(JsonPath.<Integer>read(stats, "$.data.weekendDays")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(stats, "$.data.destinations")).isEqualTo(3);
        assertThat(JsonPath.<Double>read(stats, "$.data.avgDays")).isEqualTo(2.7);
        assertThat(JsonPath.<String>read(stats, "$.data.longest.destination")).isEqualTo("上海");
        assertThat(JsonPath.<Integer>read(stats, "$.data.longest.days")).isEqualTo(3);
        assertThat(JsonPath.<Integer>read(stats, "$.data.monthly.length()")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(stats, "$.data.monthly[0].days")).isEqualTo(8);
        // 上一个等长时间段（12 月 2 日至 12 月 31 日）只包含那次跨年出差在 12 月的两天
        assertThat(JsonPath.<Integer>read(stats, "$.data.prev.tripCount")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(stats, "$.data.prev.days")).isEqualTo(2);
        // 跨年的两个月分别汇总：12 月 2 天、1 月 6 天
        String both = call(get("/api/trip/stats").param("start", "2025-12-01").param("end", "2026-01-31")
                .header("Authorization", token));
        assertThat(JsonPath.<List<Integer>>read(both, "$.data.monthly[*].days")).containsExactly(2, 8);

        // 列表只返回与时间段有交集的出差，并按出发日期倒序
        String list = call(get("/api/trip/list").param("start", "2025-12-31").param("end", "2026-01-10")
                .header("Authorization", token));
        assertThat(JsonPath.<List<String>>read(list, "$.data[*].destination")).containsExactly("上海", "北京", "武汉");

        // 按关键词筛选
        String found = call(get("/api/trip/list").param("keyword", "上海").header("Authorization", token));
        assertThat(JsonPath.<List<String>>read(found, "$.data[*].destination")).containsExactly("上海");
    }

    @Test
    void overlappingTripsAreReportedButSaved() throws Exception {
        add("2026-04-06", "2026-04-08", "成都");
        // 首尾相接不算重叠
        String next = call(post("/api/trip").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-04-09\",\"endDate\":\"2026-04-10\",\"destination\":\"重庆\",\"purpose\":\"交流\"}"));
        assertThat(JsonPath.<Integer>read(next, "$.data.conflicts.length()")).isZero();
        // 日期重叠时照常保存，并返回重叠的那条
        String overlap = call(post("/api/trip").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-04-08\",\"endDate\":\"2026-04-09\",\"destination\":\"西安\",\"purpose\":\"汇报\"}"));
        assertThat(JsonPath.<List<String>>read(overlap, "$.data.conflicts[*].destination")).containsExactly("重庆", "成都");
    }

    @Test
    void exportCsvContainsTripsInRange() throws Exception {
        add("2026-05-11", "2026-05-12", "广州");
        add("2026-06-01", "2026-06-03", "深圳");
        MvcResult r = mvc.perform(get("/api/trip/export").param("start", "2026-05-01").param("end", "2026-05-31")
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andReturn();
        String text = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(text).startsWith("\uFEFF出发日期,返回日期,天数,工作日,周末,地点,事项,类型,备注");
        assertThat(text.split("\r\n")).hasSize(2);
        assertThat(text).contains("\"2026-05-11\",\"2026-05-12\",2,2,0,\"广州\",\"现场支持\",\"客户拜访\"");
        assertThat(text).doesNotContain("深圳");
        assertThat(r.getResponse().getHeader("Content-Disposition")).contains("filename*=UTF-8''");
    }

    @Test
    void travelAssistantIsABuiltInApp() throws Exception {
        String apps = call(get("/api/portal/apps/enabled").header("Authorization", token));
        List<?> travel = JsonPath.read(apps, "$.data[?(@.name=='出差助手')]");
        assertThat(travel).hasSize(1);
        assertThat(JsonPath.<String>read(travel.get(0), "$.url")).isEqualTo("/travel");
        assertThat(JsonPath.<String>read(travel.get(0), "$.openMode")).isEqualTo("INTERNAL");
    }
}
