package com.smartportal.module.model.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.entity.UsageLogDO;
import com.smartportal.module.model.mapper.UsageLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 写入调用日志：记录 token、耗时与费用；流式响应拿不到用量时按文本长度估算 */
@Component
@RequiredArgsConstructor
public class UsageLogger {

    private static final int ERROR_LEN = 480;

    private final UsageLogMapper usageLogMapper;

    /**
     * @param promptTokens 为 null 表示供应商没有返回用量，按 promptText 估算
     */
    public void log(Long userId, ModelProviderDO p, Integer promptTokens, Integer completionTokens,
                    String promptText, String output, long costMs, boolean ok, String error, String scene) {
        boolean estimated = false;
        if (promptTokens == null && completionTokens == null && promptText != null) {
            promptTokens = UsageCalculator.estimateTokens(promptText);
            completionTokens = UsageCalculator.estimateTokens(output);
            estimated = true;
        }
        UsageLogDO l = new UsageLogDO();
        l.setUserId(userId);
        l.setProviderCode(p.getCode());
        l.setModelName(p.getModelName());
        l.setPromptTokens(promptTokens);
        l.setCompletionTokens(completionTokens);
        l.setCost(UsageCalculator.cost(p, promptTokens, completionTokens));
        l.setScene(scene);
        l.setEstimated(estimated ? 1 : 0);
        l.setCostMs((int) Math.min(costMs, Integer.MAX_VALUE));
        l.setSuccess(ok ? 1 : 0);
        if (error != null) {
            l.setErrorMsg(error.length() > ERROR_LEN ? error.substring(0, ERROR_LEN) : error);
        }
        usageLogMapper.insert(l);
    }

    /** 把多条消息拼成一段文本，用于估算输入 token */
    public static String join(List<com.smartportal.module.model.spi.ChatMessage> messages) {
        StringBuilder sb = new StringBuilder();
        messages.forEach(m -> sb.append(m.content()).append('\n'));
        return sb.toString();
    }
}
