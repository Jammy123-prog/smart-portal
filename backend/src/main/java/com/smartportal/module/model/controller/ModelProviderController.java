package com.smartportal.module.model.controller;

import com.smartportal.common.R;
import com.smartportal.module.model.dto.ProviderSaveReq;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.service.ModelProviderService;
import com.smartportal.module.model.service.QuotaService;
import com.smartportal.module.model.service.UsageStatService;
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

import java.util.List;
import java.util.Map;

@Tag(name = "模型供应商")
@RestController
@RequestMapping("/api/model")
@RequiredArgsConstructor
public class ModelProviderController {

    private final ModelProviderService providerService;
    private final UsageStatService usageStatService;
    private final QuotaService quotaService;

    @Operation(summary = "供应商列表（密钥脱敏）")
    @GetMapping("/providers")
    public R<List<ModelProviderDO>> list() {
        return R.ok(providerService.list());
    }

    @Operation(summary = "支持的协议类型")
    @GetMapping("/providers/types")
    public R<List<Map<String, String>>> types() {
        return R.ok(providerService.types());
    }

    @Operation(summary = "新增/修改供应商")
    @PostMapping("/providers")
    @RequireAdmin
    public R<ModelProviderDO> save(@Valid @RequestBody ProviderSaveReq req) {
        return R.ok(providerService.save(req));
    }

    @Operation(summary = "删除供应商")
    @DeleteMapping("/providers/{id}")
    @RequireAdmin
    public R<Void> delete(@PathVariable Long id) {
        providerService.delete(id);
        return R.ok();
    }

    @Operation(summary = "连通性测试")
    @PostMapping("/providers/{id}/test")
    @RequireAdmin
    public R<Map<String, Object>> test(@PathVariable Long id) {
        return R.ok(providerService.test(UserContextHolder.getUserId(), id));
    }

    @Operation(summary = "费用与配额提醒：今日用量达到上限 80% 的供应商")
    @GetMapping("/quota/alerts")
    public R<List<QuotaService.Alert>> alerts() {
        return R.ok(quotaService.alerts());
    }

    @Operation(summary = "拉取供应商可用模型列表")
    @PostMapping("/providers/models")
    @RequireAdmin
    public R<List<String>> models(@RequestBody ModelListReq req) {
        return R.ok(providerService.listModels(req.type(), req.baseUrl(), req.apiKey()));
    }

    public record ModelListReq(String type, String baseUrl, String apiKey) {
    }

    @Operation(summary = "调用统计（近 N 天）")
    @GetMapping("/stats")
    public R<UsageStatService.Stats> stats(@RequestParam(defaultValue = "7") int days) {
        return R.ok(usageStatService.stats(days));
    }
}
