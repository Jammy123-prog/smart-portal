package com.smartportal.module.portal.controller;

import com.smartportal.common.R;
import com.smartportal.module.portal.service.ActivityService;
import com.smartportal.module.portal.service.BriefingService;
import com.smartportal.security.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** AI 今日简报与个人活跃度 */
@Tag(name = "今日简报与活跃度")
@RestController
@RequestMapping("/api/portal")
@RequiredArgsConstructor
public class BriefingController {

    private final BriefingService briefingService;
    private final ActivityService activityService;

    @Operation(summary = "生成今日简报（可指定供应商，为空则使用默认模型）")
    @PostMapping("/briefing/generate")
    public R<BriefingService.Result> generate(@RequestBody(required = false) Map<String, String> body) {
        return R.ok(briefingService.generate(UserContextHolder.getUserId(), body == null ? null : body.get("providerCode")));
    }

    @Operation(summary = "我的活跃度：近 N 周每天打开应用与对话的次数")
    @GetMapping("/activity")
    public R<ActivityService.Activity> activity(@RequestParam(defaultValue = "12") int weeks) {
        return R.ok(activityService.activity(UserContextHolder.getUserId(), weeks));
    }
}
