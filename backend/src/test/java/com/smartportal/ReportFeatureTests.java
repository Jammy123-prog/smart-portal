package com.smartportal;

import com.jayway.jsonpath.JsonPath;
import com.smartportal.module.report.service.DocxKit;
import com.smartportal.support.MockModelServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 周报助手：工作记录、Word 模板、生成与导出 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:portal-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class ReportFeatureTests {

    static MockModelServer mock;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DocxKit docx;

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
        MvcResult r = mvc.perform(req).andExpect(status().isOk()).andReturn();
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String addLog(String date, String content) throws Exception {
        return call(post("/api/report/logs").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"workDate\":\"" + date + "\",\"content\":\"" + content + "\"}"));
    }

    /** 清空近一年的工作记录，避免多个用例之间的数据相互影响 */
    private void clearLogs() throws Exception {
        LocalDate now = LocalDate.now();
        String list = call(get("/api/report/logs").param("start", now.minusYears(1).toString())
                .param("end", now.toString()).header("Authorization", token));
        for (Object id : (List<?>) JsonPath.read(list, "$.data[*].id")) {
            call(delete("/api/report/logs/" + id).header("Authorization", token));
        }
    }

    private String provider(String model) throws Exception {
        String code = "rp_" + System.nanoTime();
        String json = call(post("/api/model/providers").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\",\"name\":\"周报测试模型\",\"type\":\"OPENAI_COMPAT\","
                        + "\"baseUrl\":\"" + mock.baseUrl + "\",\"apiKey\":\"sk-test\",\"modelName\":\"" + model + "\"}"));
        return code;
    }

    private String generate(String code, String start, String end, String extra) throws Exception {
        return call(post("/api/report/generate").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"providerCode\":\"" + code + "\",\"startDate\":\"" + start + "\",\"endDate\":\"" + end + "\"" + extra + "}"));
    }

    @Test
    void workLogsAreKeptByDate() throws Exception {
        login();
        clearLogs();
        LocalDate day = LocalDate.now().minusDays(2);
        String d = day.toString();
        String json = addLog(d, "完成周报助手接口开发");
        int id = ((Number) JsonPath.read(json, "$.data.id")).intValue();
        addLog(d, "修复登录超时问题");
        String month = d.substring(0, 7);
        String start = day.withDayOfMonth(1).toString(), end = day.withDayOfMonth(day.lengthOfMonth()).toString();

        String list = call(get("/api/report/logs").param("start", start).param("end", end).header("Authorization", token));
        assertThat((List<?>) JsonPath.read(list, "$.data[?(@.content == '完成周报助手接口开发')].content"))
                .hasSize(1);
        assertThat((Integer) JsonPath.read(list, "$.data.length()")).isGreaterThanOrEqualTo(2);

        call(put("/api/report/logs/" + id).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"完成周报助手接口开发与自测\"}"));
        assertThat(JsonPath.read(call(get("/api/report/logs").param("start", start).param("end", end)
                .header("Authorization", token)), "$.data[?(@.id == " + id + ")].content").toString())
                .contains("完成周报助手接口开发与自测");

        String marked = call(get("/api/report/logs/marked").param("month", month).header("Authorization", token));
        assertThat(marked).contains(d);

        call(delete("/api/report/logs/" + id).header("Authorization", token));
        String after = call(get("/api/report/logs").param("start", start).param("end", end).header("Authorization", token));
        assertThat((Integer) JsonPath.read(after, "$.data.length()")).isGreaterThanOrEqualTo(1);
        assertThat(after).doesNotContain("完成周报助手接口开发与自测");
    }

    @Test
    void templateIsReadAndUsedWhenExporting() throws Exception {
        login();
        byte[] template = docx.build("# 公司周报模板\n\n## 一、本周工作\n\n请填写本周工作内容\n\n## 二、下周计划\n\n请填写下周计划", null);
        MockMultipartFile file = new MockMultipartFile("file", "周报模板.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", template);
        String info = call(multipart("/api/report/template").file(file).header("Authorization", token));
        assertThat((String) JsonPath.read(info, "$.data.fileName")).isEqualTo("周报模板.docx");
        assertThat(info).contains("【文档标题】公司周报模板").contains("【二级标题】一、本周工作").contains("请填写本周工作内容");

        // 非法文件被拒绝
        mvc.perform(multipart("/api/report/template")
                        .file(new MockMultipartFile("file", "x.docx", "application/octet-stream", "not a docx".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", token))
                .andExpect(jsonPath("$.code").value(4003));

        // 上传新模板会替换旧模板
        call(multipart("/api/report/template").file(file).header("Authorization", token));
        String again = call(get("/api/report/template").header("Authorization", token));
        assertThat((Integer) JsonPath.read(again, "$.data.id")).isNotNull();

        call(delete("/api/report/template").header("Authorization", token));
        assertThat((Object) JsonPath.read(call(get("/api/report/template").header("Authorization", token)), "$.data")).isNull();
    }

    @Test
    void reportIsGeneratedFromLogsAndExportedAsWord() throws Exception {
        login();
        clearLogs();
        String code = provider("echo-model");
        LocalDate end = LocalDate.now().minusDays(1), start = end.minusDays(6);
        addLog(end.toString(), "完成周报助手接口开发");
        addLog(start.toString(), "梳理了周报需求");

        // 没有记录的时间段不能生成
        String empty = LocalDate.now().minusDays(40).toString();
        String failed = generate(code, empty, empty, "");
        assertThat((Integer) JsonPath.read(failed, "$.code")).isEqualTo(3009);

        String json = generate(code, start.toString(), end.toString(), ",\"requirements\":\"语气简洁\"");
        int id = ((Number) JsonPath.read(json, "$.data.id")).intValue();
        assertThat((String) JsonPath.read(json, "$.data.title")).isEqualTo("工作周报（12月15日—12月21日）");
        String content = JsonPath.read(json, "$.data.content");
        assertThat(content).startsWith("# 工作周报").doesNotContain("```").contains("| 登录模块 | 100% |");
        assertThat((Integer) JsonPath.read(json, "$.data.logCount")).isGreaterThanOrEqualTo(2);

        // 工作记录与补充要求都发给了模型
        assertThat(mock.lastBody).contains("完成周报助手接口开发").contains("梳理了周报需求").contains("语气简洁");

        MvcResult doc = mvc.perform(get("/api/report/" + id + "/docx").header("Authorization", token))
                .andExpect(status().isOk()).andReturn();
        byte[] bytes = doc.getResponse().getContentAsByteArray();
        assertThat(doc.getResponse().getHeader("Content-Disposition")).contains("attachment").contains(".docx");
        String document = part(bytes, "word/document.xml");
        // 加粗内容是独立的一段文字（带 <w:b/>），其余文字紧随其后
        assertThat(document).contains("<w:b/>").contains("登录模块开发").contains("工作周报").contains("<w:tbl>").contains("下周计划");
        // 没有模板时使用内置样式
        assertThat(document).contains("w:val=\"Title\"").contains("w:val=\"Heading2\"");

        // 保存修改后导出的是修改后的内容
        call(put("/api/report/" + id).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"# 手改周报\\n\\n## 本周工作\\n\\n- 手动修改的内容\"}"));
        assertThat(part(bytesOf(id), "word/document.xml")).contains("手动修改的内容");

        String list = call(get("/api/report/list").header("Authorization", token));
        assertThat((Integer) JsonPath.read(list, "$.data.length()")).isGreaterThanOrEqualTo(1);

        call(delete("/api/report/" + id).header("Authorization", token));
        String gone = call(get("/api/report/" + id).header("Authorization", token));
        assertThat((Integer) JsonPath.read(gone, "$.code")).isEqualTo(3008);
    }

    @Test
    void templateStylesAreKeptInExport() throws Exception {
        login();
        String code = provider("echo-model");
        byte[] template = docx.build("# 公司周报模板\n\n## 一、本周工作\n\n请填写本周工作内容", null);
        call(multipart("/api/report/template")
                .file(new MockMultipartFile("file", "模板.docx", "application/octet-stream", template))
                .header("Authorization", token));
        LocalDate end = LocalDate.now().minusDays(1);
        addLog(end.toString(), "写单元测试");

        String json = generate(code, end.minusDays(6).toString(), end.toString(), "");
        int id = ((Number) JsonPath.read(json, "$.data.id")).intValue();
        assertThat((String) JsonPath.read(json, "$.data.templateName")).isEqualTo("模板.docx");
        assertThat(mock.lastBody).contains("模板大纲").contains("请填写本周工作内容");
        assertThat(part(bytesOf(id), "word/document.xml")).contains("w:val=\"Heading2\"").contains("w:val=\"Title\"");
    }

    private byte[] bytesOf(int id) throws Exception {
        return mvc.perform(get("/api/report/" + id + "/docx").header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    @Test
    void numericStyleIdsAreResolvedByStyleName() throws Exception {
        // 中文版 Word 保存的模板中，标题样式的编号通常是数字（如 2 = 标题 1，5 = 标题），需要按样式名称判断层级
        byte[] template = zip(Map.of(
                "[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"/>",
                "word/document.xml", "<w:document xmlns:w=\"x\"><w:body>"
                        + "<w:p><w:pPr><w:pStyle w:val=\"5\"/></w:pPr><w:r><w:t>部门周报</w:t></w:r></w:p>"
                        + "<w:p><w:pPr><w:pStyle w:val=\"2\"/></w:pPr><w:r><w:t>一、本周工作</w:t></w:r></w:p>"
                        + "<w:p><w:pPr><w:pStyle w:val=\"1\"/><w:numPr/></w:pPr><w:r><w:t>列表项</w:t></w:r></w:p>"
                        + "</w:body></w:document>",
                "word/styles.xml", "<w:styles xmlns:w=\"x\">"
                        + "<w:style w:type=\"paragraph\" w:styleId=\"1\"><w:name w:val=\"Normal\"/></w:style>"
                        + "<w:style w:type=\"paragraph\" w:styleId=\"2\"><w:name w:val=\"heading 1\"/></w:style>"
                        + "<w:style w:type=\"paragraph\" w:styleId=\"5\"><w:name w:val=\"Title\"/></w:style>"
                        + "</w:styles>"));
        DocxKit.Template t = docx.read(template, "t.docx");
        assertThat(t.outline()).containsExactly("【文档标题】部门周报", "【一级标题】一、本周工作", "• 列表项");
        assertThat(t.styleId("heading 1")).isEqualTo("2");

        // 第一个一级标题作为文档标题，其后的一级标题使用“标题 1”样式
        String document = part(docx.build("# 标题\n\n# 一级标题\n\n正文", t), "word/document.xml");
        assertThat(document).contains("w:val=\"5\"").contains("w:val=\"2\"").contains("w:val=\"1\"");
    }

    private static byte[] zip(Map<String, String> parts) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos)) {
            for (Map.Entry<String, String> e : parts.entrySet()) {
                zos.putNextEntry(new java.util.zip.ZipEntry(e.getKey()));
                zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private static String part(byte[] zip, String name) throws Exception {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            Map<String, byte[]> parts = new LinkedHashMap<>();
            while ((e = zin.getNextEntry()) != null) {
                parts.put(e.getName(), zin.readAllBytes());
            }
            assertThat(parts).containsKey("[Content_Types].xml");
            return new String(parts.get(name), StandardCharsets.UTF_8);
        }
    }
}
