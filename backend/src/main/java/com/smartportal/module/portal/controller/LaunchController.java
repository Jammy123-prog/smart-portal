package com.smartportal.module.portal.controller;

import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.common.R;
import com.smartportal.module.portal.dto.LaunchConfig;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.service.AppService;
import com.smartportal.module.portal.service.LaunchAnalyzer;
import com.smartportal.module.portal.service.LaunchManager;
import com.smartportal.security.RequireAdmin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "应用一键启动")
@RestController
@RequestMapping("/api/portal/apps")
@RequiredArgsConstructor
public class LaunchController {

    private final AppService appService;
    private final LaunchAnalyzer analyzer;
    private final LaunchManager manager;

    @Operation(summary = "分析本机项目目录，生成启动方案草稿（管理员）")
    @PostMapping("/launch/analyze")
    @RequireAdmin
    public R<LaunchConfig.ProjectDraft> analyze(@RequestBody Map<String, String> body) {
        return R.ok(analyzer.analyze(body == null ? null : body.get("dir")));
    }

    @Operation(summary = "在项目目录安装依赖（管理员），结果在启动状态中查看")
    @PostMapping("/launch/install")
    @RequireAdmin
    public R<Void> install(@RequestBody Map<String, String> body) {
        manager.install(body == null ? null : body.get("dir"));
        return R.ok();
    }

    @Operation(summary = "查看应用的启动方案（管理员）")
    @GetMapping("/{id}/launch")
    @RequireAdmin
    public R<LaunchConfig> config(@PathVariable Long id) {
        return R.ok(manager.configOf(appService.require(id)));
    }

    @Operation(summary = "保存应用的启动方案（管理员），服务列表为空表示删除方案")
    @PutMapping("/{id}/launch")
    @RequireAdmin
    public R<LaunchConfig> save(@PathVariable Long id, @RequestBody LaunchConfig config) {
        if (manager.status(appService.require(id)).isBusy()) {
            throw new BusinessException(ErrorCode.LAUNCH_BUSY, "应用正在启动或停止，暂不能修改启动方案");
        }
        LaunchConfig safe = manager.validate(config);
        AppDO app = appService.require(id);
        app.setLaunchConfig(safe.hasNoServices() ? null : toJson(safe));
        appService.updateLaunchConfig(app);
        return R.ok(safe);
    }

    @Operation(summary = "一键启动：按启动方案在本机启动所需服务，进度通过 status 查询")
    @PostMapping("/{id}/launch/start")
    public R<LaunchManager.AppStatus> start(@PathVariable Long id) {
        return R.ok(manager.start(appService.require(id)));
    }

    @Operation(summary = "停止由门户启动的服务")
    @PostMapping("/{id}/launch/stop")
    public R<LaunchManager.AppStatus> stop(@PathVariable Long id) {
        return R.ok(manager.stop(appService.require(id)));
    }

    @Operation(summary = "启动状态：每个服务的状态与最近日志")
    @GetMapping("/{id}/launch/status")
    public R<LaunchManager.AppStatus> status(@PathVariable Long id) {
        return R.ok(manager.status(appService.require(id)));
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private static String toJson(LaunchConfig config) {
        try {
            return JSON.writeValueAsString(config);
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.LAUNCH_INVALID, "启动方案无法保存");
        }
    }
}
