package com.smartportal.module.portal.controller;

import com.smartportal.common.R;
import com.smartportal.module.portal.dto.AppSaveReq;
import com.smartportal.module.portal.dto.WorkbenchResp;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.service.AppHealthService;
import com.smartportal.module.portal.service.AppService;
import com.smartportal.module.portal.service.CategoryService;
import com.smartportal.module.portal.service.FileUploadService;
import com.smartportal.module.portal.service.PortalPackageService;
import com.smartportal.module.portal.service.UserSortService;
import com.smartportal.security.RequireAdmin;
import com.smartportal.security.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Tag(name = "应用中心")
@RestController
@RequestMapping("/api/portal")
@RequiredArgsConstructor
public class AppController {

    private final AppService appService;
    private final CategoryService categoryService;
    private final FileUploadService fileUploadService;
    private final PortalPackageService packageService;
    private final AppHealthService healthService;
    private final UserSortService sortService;

    @Operation(summary = "工作台：按分类分组的应用宫格，支持关键字过滤")
    @GetMapping("/workbench")
    public R<WorkbenchResp> workbench(@RequestParam(required = false) String keyword) {
        List<WorkbenchResp.Group> groups = categoryService.listEnabled().stream().map(c -> {
            WorkbenchResp.Group g = new WorkbenchResp.Group();
            g.setId(c.getId());
            g.setCode(c.getCode());
            g.setName(c.getName());
            g.setApps(appService.listEnabledByCategory(c.getId()));
            return g;
        }).toList();

        if (keyword != null && !keyword.isBlank()) {
            Map<Long, List<AppDO>> byCat = appService.search(keyword).stream()
                    .collect(Collectors.groupingBy(AppDO::getCategoryId));
            groups = groups.stream()
                    .filter(g -> byCat.containsKey(g.getId()))
                    .peek(g -> g.setApps(byCat.get(g.getId())))
                    .toList();
        }
        WorkbenchResp resp = new WorkbenchResp();
        resp.setGroups(groups);
        return R.ok(resp);
    }

    @Operation(summary = "全部启用应用（扁平列表）")
    @GetMapping("/apps/enabled")
    public R<List<AppDO>> enabled() {
        return R.ok(appService.listEnabled());
    }

    @Operation(summary = "最近使用")
    @GetMapping("/apps/recent")
    public R<List<AppDO>> recent(@RequestParam(defaultValue = "8") int limit) {
        return R.ok(appService.recent(UserContextHolder.getUserId(), Math.min(Math.max(limit, 1), 50)));
    }

    @Operation(summary = "访问排行（近 30 天）")
    @GetMapping("/apps/top")
    public R<List<AppService.TopApp>> top() {
        return R.ok(appService.topVisited(30, 10));
    }

    @Operation(summary = "记录访问（点击应用时调用）")
    @PostMapping("/apps/{id}/visit")
    public R<Void> visit(@PathVariable Long id) {
        appService.recordVisit(UserContextHolder.getUserId(), id);
        return R.ok();
    }

    @Operation(summary = "应用列表（管理）")
    @GetMapping("/apps")
    public R<List<AppDO>> list() {
        return R.ok(appService.listAll());
    }

    @Operation(summary = "新增/修改应用")
    @PostMapping("/apps")
    @RequireAdmin
    public R<AppDO> save(@Valid @RequestBody AppSaveReq req) {
        return R.ok(appService.save(req));
    }

    @Operation(summary = "删除应用")
    @DeleteMapping("/apps/{id}")
    @RequireAdmin
    public R<Void> delete(@PathVariable Long id) {
        appService.delete(id);
        return R.ok();
    }

    // ---------- 可用性监测 ----------

    @Operation(summary = "应用可用性：最近一次探测结果（appId -> 状态）")
    @GetMapping("/apps/health")
    public R<Map<Long, AppHealthService.Status>> appHealth() {
        return R.ok(healthService.latest());
    }

    @Operation(summary = "手动探测应用可用性；ids 为空时检测全部启用应用")
    @PostMapping("/apps/health/check")
    @RequireAdmin
    public R<Map<Long, AppHealthService.Status>> checkHealth(@RequestBody(required = false) List<Long> ids) {
        return R.ok(healthService.check(ids));
    }

    // ---------- 个人排序 ----------

    @Operation(summary = "当前用户的自定义应用顺序（appId -> 序号）")
    @GetMapping("/apps/order")
    public R<Map<Long, Integer>> myOrder() {
        return R.ok(sortService.orderOf(UserContextHolder.getUserId()));
    }

    @Operation(summary = "保存当前用户的自定义顺序")
    @PostMapping("/apps/order")
    public R<Void> saveOrder(@RequestBody List<Long> appIds) {
        sortService.save(UserContextHolder.getUserId(), appIds);
        return R.ok();
    }

    @Operation(summary = "恢复某分组内应用的默认顺序")
    @DeleteMapping("/apps/order")
    public R<Void> resetOrder(@RequestParam Long categoryId) {
        sortService.reset(UserContextHolder.getUserId(), categoryId);
        return R.ok();
    }

    @Operation(summary = "导出应用与分类（JSON）")
    @GetMapping("/export")
    @RequireAdmin
    public R<PortalPackageService.PortalPackage> export() {
        return R.ok(packageService.export());
    }

    @Operation(summary = "导入应用与分类（按分类编码 + 应用名匹配，存在则更新）")
    @PostMapping("/import")
    @RequireAdmin
    public R<Map<String, Integer>> importPackage(@RequestBody PortalPackageService.PortalPackage pkg) {
        return R.ok(packageService.importPackage(pkg));
    }

    @Operation(summary = "上传图标")
    @PostMapping("/upload")
    @RequireAdmin
    public R<UploadResp> upload(@RequestParam("file") MultipartFile file) {
        return R.ok(new UploadResp(fileUploadService.uploadImage(file)));
    }

    public record UploadResp(String url) {
    }
}
