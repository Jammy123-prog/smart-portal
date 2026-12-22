package com.smartportal.module.model.service;

import com.smartportal.module.model.entity.ModelProviderDO;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** token 数与费用的估算、计算 */
public final class UsageCalculator {

    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

    private UsageCalculator() {
    }

    /** 按供应商单价（元 / 千 token）计算一次调用的费用（元）；未配置单价时返回 0 */
    public static BigDecimal cost(ModelProviderDO provider, Integer promptTokens, Integer completionTokens) {
        BigDecimal in = nvl(provider.getInputPrice());
        BigDecimal out = nvl(provider.getOutputPrice());
        if (in.signum() == 0 && out.signum() == 0) {
            return BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP);
        }
        BigDecimal pt = BigDecimal.valueOf(promptTokens == null ? 0 : promptTokens);
        BigDecimal ct = BigDecimal.valueOf(completionTokens == null ? 0 : completionTokens);
        return pt.multiply(in).add(ct.multiply(out)).divide(THOUSAND, 6, RoundingMode.HALF_UP);
    }

    /** 粗略估算 token 数：ASCII 约每 4 个字符 1 个 token，中文等非 ASCII 字符约每字 0.7 个 token */
    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int ascii = 0;
        int other = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (cp < 128) {
                ascii++;
            } else {
                other++;
            }
            i += Character.charCount(cp);
        }
        return (int) Math.ceil(ascii / 4.0 + other * 0.7);
    }

    private static BigDecimal nvl(BigDecimal b) {
        return b == null ? BigDecimal.ZERO : b;
    }
}
