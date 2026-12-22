package com.smartportal.module.report.controller;

import com.smartportal.common.R;
import com.smartportal.module.report.entity.ReportDO;
import com.smartportal.module.report.entity.WorkLogDO;
import com.smartportal.module.report.service.ReportService;
import com.smartportal.module.report.service.ReportService.ContentReq;
import com.smartportal.module.report.service.ReportService.GenerateReq;
import com.smartportal.module.report.service.ReportService.LogReq;
import com.smartportal.module.report.service.ReportService.TemplateInfo;
import com.smartportal.security.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

@Tag(name = "周报助手")
@RestController
@RequestMapping("/api/report")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    // ---------- 工作记录 ----------

    @Operation(summary = "某段时间内的工作记录")
    @GetMapping("/logs")
    public R<List<WorkLogDO>> logs(@RequestParam(required = false) String start, @RequestParam(required = false) String end) {
        return R.ok(reportService.listLogs(UserContextHolder.getUserId(), date(start), date(end)));
    }

    @Operation(summary = "有工作记录的日期（按月）")
    @GetMapping("/logs/marked")
    public R<List<LocalDate>> marked(@RequestParam String month) {
        return R.ok(reportService.markedDates(UserContextHolder.getUserId(), LocalDate.parse(month + "-01")));
    }

    @Operation(summary = "按关键词检索工作记录")
    @GetMapping("/logs/search")
    public R<List<WorkLogDO>> searchLogs(@RequestParam String keyword) {
        return R.ok(reportService.searchLogs(UserContextHolder.getUserId(), keyword));
    }

    @Operation(summary = "记一条工作内容")
    @PostMapping("/logs")
    public R<WorkLogDO> addLog(@RequestBody LogReq req) {
        return R.ok(reportService.addLog(UserContextHolder.getUserId(), req));
    }

    @Operation(summary = "修改工作记录")
    @PutMapping("/logs/{id}")
    public R<WorkLogDO> updateLog(@PathVariable Long id, @RequestBody LogReq req) {
        return R.ok(reportService.updateLog(UserContextHolder.getUserId(), id, req));
    }

    @Operation(summary = "删除工作记录")
    @DeleteMapping("/logs/{id}")
    public R<Void> deleteLog(@PathVariable Long id) {
        reportService.deleteLog(UserContextHolder.getUserId(), id);
        return R.ok(null);
    }

    @Operation(summary = "把时间段内已完成的待办带入工作记录，返回带入条数")
    @PostMapping("/logs/import-todos")
    public R<java.util.Map<String, Integer>> importTodos(@RequestBody ImportReq req) {
        int n = reportService.importTodos(UserContextHolder.getUserId(), date(req.start()), date(req.end()));
        return R.ok(java.util.Map.of("imported", n));
    }

    public record ImportReq(String start, String end) {
    }

    // ---------- Word 模板 ----------

    @Operation(summary = "我的周报模板")
    @GetMapping("/template")
    public R<TemplateInfo> template() {
        return R.ok(reportService.templateInfo(UserContextHolder.getUserId()));
    }

    @Operation(summary = "上传周报模板（.docx）")
    @PostMapping("/template")
    public R<TemplateInfo> uploadTemplate(@RequestParam("file") MultipartFile file) {
        return R.ok(reportService.saveTemplate(UserContextHolder.getUserId(), file));
    }

    @Operation(summary = "删除周报模板")
    @DeleteMapping("/template")
    public R<Void> deleteTemplate() {
        reportService.deleteTemplate(UserContextHolder.getUserId());
        return R.ok(null);
    }

    // ---------- 生成与管理 ----------

    @Operation(summary = "生成周报")
    @PostMapping("/generate")
    public R<ReportDO> generate(@RequestBody GenerateReq req) {
        return R.ok(reportService.generate(UserContextHolder.getUserId(), req));
    }

    @Operation(summary = "我的周报列表")
    @GetMapping("/list")
    public R<List<ReportDO>> list() {
        return R.ok(reportService.list(UserContextHolder.getUserId()));
    }

    @Operation(summary = "周报详情")
    @GetMapping("/{id}")
    public R<ReportDO> get(@PathVariable Long id) {
        return R.ok(reportService.get(UserContextHolder.getUserId(), id));
    }

    @Operation(summary = "保存周报修改")
    @PutMapping("/{id}")
    public R<ReportDO> update(@PathVariable Long id, @RequestBody ContentReq req) {
        return R.ok(reportService.update(UserContextHolder.getUserId(), id, req));
    }

    @Operation(summary = "删除周报")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        reportService.delete(UserContextHolder.getUserId(), id);
        return R.ok(null);
    }

    @Operation(summary = "导出为 Word")
    @GetMapping("/{id}/docx")
    public ResponseEntity<ByteArrayResource> export(@PathVariable Long id, HttpServletRequest request) {
        Long userId = UserContextHolder.getUserId();
        byte[] bytes = reportService.exportDocx(userId, id);
        String name = reportService.get(userId, id).getTitle() + ".docx";
        // 文件名用 RFC 5987 编码，保证中文在各浏览器中正常显示
        String encoded = java.net.URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        ContentDisposition disposition = ContentDisposition.parse("attachment; filename=\"report.docx\"; filename*=UTF-8''" + encoded);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .contentLength(bytes.length)
                .body(new ByteArrayResource(bytes));
    }

    private static LocalDate date(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
