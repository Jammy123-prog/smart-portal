package com.smartportal.module.model.service;

import com.smartportal.common.BusinessException;
import com.smartportal.module.model.dto.CompareReq;
import com.smartportal.module.model.dto.CompareResp;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.spi.ChatMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** 模型对比：同一个问题同时发给多个模型，并排比较回答、耗时与费用 */
@Service
@RequiredArgsConstructor
public class CompareService {

    private static final String SCENE_COMPARE = "COMPARE";

    private final ModelProviderService providerService;
    private final QuotaService quotaService;
    private final ChatService chatService;
    /** 对比请求相互独立，用虚拟线程并行执行 */
    private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();

    public CompareResp compare(Long userId, CompareReq req) {
        List<java.util.concurrent.Callable<CompareResp.Item>> tasks = new ArrayList<>();
        for (String code : req.providerCodes()) {
            tasks.add(() -> run(userId, code, req.content(), req.temperature()));
        }
        List<CompareResp.Item> results = new ArrayList<>();
        try {
            for (Future<CompareResp.Item> f : pool.invokeAll(tasks)) {
                results.add(f.get());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(com.smartportal.common.ErrorCode.INTERNAL_ERROR, "对比请求被中断");
        } catch (java.util.concurrent.ExecutionException e) {
            throw new BusinessException(com.smartportal.common.ErrorCode.INTERNAL_ERROR, "对比请求失败：" + e.getCause());
        }
        return new CompareResp(req.content(), results);
    }

    private CompareResp.Item run(Long userId, String code, String content, Double temperature) {
        ModelProviderDO p = providerService.findByCodeEnabled(code);
        if (p == null) {
            return CompareResp.Item.fail(code, code, "模型不存在或已停用");
        }
        try {
            quotaService.assertAllowed(p);
        } catch (BusinessException e) {
            return CompareResp.Item.fail(code, p.getName(), e.getMessage());
        }
        try {
            ChatService.Outcome o = chatService.callWithFallback(userId, p, p.getSystemPrompt(),
                    List.of(ChatMessage.user(content)), temperature, SCENE_COMPARE);
            if (o.result().content() == null || o.result().content().isBlank()) {
                return CompareResp.Item.fail(code, p.getName(), "模型没有返回内容");
            }
            // 流式或部分供应商不返回用量时，与调用日志保持一致，按文本长度估算
            Integer pt = o.result().promptTokens();
            Integer ct = o.result().completionTokens();
            if (pt == null && ct == null) {
                pt = UsageCalculator.estimateTokens(p.getSystemPrompt() == null ? "" : p.getSystemPrompt() + "\n" + content);
                ct = UsageCalculator.estimateTokens(o.result().content());
            }
            return new CompareResp.Item(code, o.provider().getName(), o.provider().getModelName(), true,
                    o.result().content(), pt, ct,
                    UsageCalculator.cost(o.provider(), pt, ct), o.costMs(), o.switched(), null);
        } catch (BusinessException e) {
            return CompareResp.Item.fail(code, p.getName(), e.getMessage());
        }
    }
}
