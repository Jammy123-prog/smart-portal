package com.smartportal.module.pm.controller;

import com.smartportal.common.R;
import com.smartportal.module.pm.entity.PmApprovalDO;
import com.smartportal.module.pm.entity.PmBlockerDO;
import com.smartportal.module.pm.entity.PmLogDO;
import com.smartportal.module.pm.entity.PmMilestoneDO;
import com.smartportal.module.pm.entity.PmProjectDO;
import com.smartportal.module.pm.entity.PmResourceDO;
import com.smartportal.module.pm.service.PmService;
import com.smartportal.module.pm.service.PmService.ApprovalReq;
import com.smartportal.module.pm.service.PmService.BlockerReq;
import com.smartportal.module.pm.service.PmService.Detail;
import com.smartportal.module.pm.service.PmService.Item;
import com.smartportal.module.pm.service.PmService.LogReq;
import com.smartportal.module.pm.service.PmService.MilestoneReq;
import com.smartportal.module.pm.service.PmService.Overview;
import com.smartportal.module.pm.service.PmService.ProjectReq;
import com.smartportal.module.pm.service.PmService.ResourceReq;
import com.smartportal.security.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Tag(name = "项目管理助手")
@RestController
@RequestMapping("/api/pm")
@RequiredArgsConstructor
public class PmController {

    private final PmService pmService;

    // ---------- 项目 ----------

    @Operation(summary = "项目列表，每个项目带未完成的节点、卡点、资源、审批数量")
    @GetMapping("/projects")
    public R<List<Item>> list(@RequestParam(required = false) String keyword, @RequestParam(required = false) String status) {
        return R.ok(pmService.list(UserContextHolder.getUserId(), keyword, status));
    }

    @Operation(summary = "总览：各状态数量、逾期与即将到期，以及近期需要处理的事项")
    @GetMapping("/overview")
    public R<Overview> overview() {
        return R.ok(pmService.overview(UserContextHolder.getUserId()));
    }

    @Operation(summary = "项目详情：进展记录、节点、卡点、所需资源、审批")
    @GetMapping("/projects/{id}")
    public R<Detail> detail(@PathVariable Long id) {
        return R.ok(pmService.detail(UserContextHolder.getUserId(), id));
    }

    @Operation(summary = "导出项目清单（CSV）")
    @GetMapping("/export")
    public ResponseEntity<ByteArrayResource> export(@RequestParam(required = false) String status) {
        PmService.CsvFile file = pmService.exportCsv(UserContextHolder.getUserId(), status);
        // 文件名用 RFC 5987 编码，保证中文在各浏览器中正常显示
        String encoded = URLEncoder.encode(file.name(), StandardCharsets.UTF_8).replace("+", "%20");
        ContentDisposition disposition = ContentDisposition.parse("attachment; filename=\"projects.csv\"; filename*=UTF-8''" + encoded);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .contentLength(file.bytes().length)
                .body(new ByteArrayResource(file.bytes()));
    }

    @Operation(summary = "新建项目")
    @PostMapping("/projects")
    public R<PmProjectDO> add(@RequestBody ProjectReq req) {
        return R.ok(pmService.addProject(UserContextHolder.getUserId(), req));
    }

    @Operation(summary = "修改项目")
    @PutMapping("/projects/{id}")
    public R<PmProjectDO> update(@PathVariable Long id, @RequestBody ProjectReq req) {
        return R.ok(pmService.updateProject(UserContextHolder.getUserId(), id, req));
    }

    @Operation(summary = "删除项目及其全部明细")
    @DeleteMapping("/projects/{id}")
    public R<Void> delete(@PathVariable Long id) {
        pmService.deleteProject(UserContextHolder.getUserId(), id);
        return R.ok(null);
    }

    // ---------- 进展记录 ----------

    @Operation(summary = "记一条进展，填写进度时会同步更新项目进度")
    @PostMapping("/projects/{id}/logs")
    public R<PmLogDO> addLog(@PathVariable Long id, @RequestBody LogReq req) {
        return R.ok(pmService.addLog(UserContextHolder.getUserId(), id, req));
    }

    @PutMapping("/projects/{id}/logs/{cid}")
    public R<PmLogDO> updateLog(@PathVariable Long id, @PathVariable Long cid, @RequestBody LogReq req) {
        return R.ok(pmService.updateLog(UserContextHolder.getUserId(), id, cid, req));
    }

    @DeleteMapping("/projects/{id}/logs/{cid}")
    public R<Void> deleteLog(@PathVariable Long id, @PathVariable Long cid) {
        pmService.deleteLog(UserContextHolder.getUserId(), id, cid);
        return R.ok(null);
    }

    // ---------- 节点 ----------

    @Operation(summary = "添加节点")
    @PostMapping("/projects/{id}/milestones")
    public R<PmMilestoneDO> addMilestone(@PathVariable Long id, @RequestBody MilestoneReq req) {
        return R.ok(pmService.addMilestone(UserContextHolder.getUserId(), id, req));
    }

    @PutMapping("/projects/{id}/milestones/{cid}")
    public R<PmMilestoneDO> updateMilestone(@PathVariable Long id, @PathVariable Long cid, @RequestBody MilestoneReq req) {
        return R.ok(pmService.updateMilestone(UserContextHolder.getUserId(), id, cid, req));
    }

    @DeleteMapping("/projects/{id}/milestones/{cid}")
    public R<Void> deleteMilestone(@PathVariable Long id, @PathVariable Long cid) {
        pmService.deleteMilestone(UserContextHolder.getUserId(), id, cid);
        return R.ok(null);
    }

    // ---------- 卡点 ----------

    @Operation(summary = "记录卡点")
    @PostMapping("/projects/{id}/blockers")
    public R<PmBlockerDO> addBlocker(@PathVariable Long id, @RequestBody BlockerReq req) {
        return R.ok(pmService.addBlocker(UserContextHolder.getUserId(), id, req));
    }

    @PutMapping("/projects/{id}/blockers/{cid}")
    public R<PmBlockerDO> updateBlocker(@PathVariable Long id, @PathVariable Long cid, @RequestBody BlockerReq req) {
        return R.ok(pmService.updateBlocker(UserContextHolder.getUserId(), id, cid, req));
    }

    @DeleteMapping("/projects/{id}/blockers/{cid}")
    public R<Void> deleteBlocker(@PathVariable Long id, @PathVariable Long cid) {
        pmService.deleteBlocker(UserContextHolder.getUserId(), id, cid);
        return R.ok(null);
    }

    // ---------- 所需资源 ----------

    @Operation(summary = "添加所需资源")
    @PostMapping("/projects/{id}/resources")
    public R<PmResourceDO> addResource(@PathVariable Long id, @RequestBody ResourceReq req) {
        return R.ok(pmService.addResource(UserContextHolder.getUserId(), id, req));
    }

    @PutMapping("/projects/{id}/resources/{cid}")
    public R<PmResourceDO> updateResource(@PathVariable Long id, @PathVariable Long cid, @RequestBody ResourceReq req) {
        return R.ok(pmService.updateResource(UserContextHolder.getUserId(), id, cid, req));
    }

    @DeleteMapping("/projects/{id}/resources/{cid}")
    public R<Void> deleteResource(@PathVariable Long id, @PathVariable Long cid) {
        pmService.deleteResource(UserContextHolder.getUserId(), id, cid);
        return R.ok(null);
    }

    // ---------- 审批 ----------

    @Operation(summary = "添加审批事项，未指定审批领导时使用项目上设置的审批领导")
    @PostMapping("/projects/{id}/approvals")
    public R<PmApprovalDO> addApproval(@PathVariable Long id, @RequestBody ApprovalReq req) {
        return R.ok(pmService.addApproval(UserContextHolder.getUserId(), id, req));
    }

    @PutMapping("/projects/{id}/approvals/{cid}")
    public R<PmApprovalDO> updateApproval(@PathVariable Long id, @PathVariable Long cid, @RequestBody ApprovalReq req) {
        return R.ok(pmService.updateApproval(UserContextHolder.getUserId(), id, cid, req));
    }

    @DeleteMapping("/projects/{id}/approvals/{cid}")
    public R<Void> deleteApproval(@PathVariable Long id, @PathVariable Long cid) {
        pmService.deleteApproval(UserContextHolder.getUserId(), id, cid);
        return R.ok(null);
    }
}
