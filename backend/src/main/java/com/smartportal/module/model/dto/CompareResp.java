package com.smartportal.module.model.dto;

import java.math.BigDecimal;
import java.util.List;

/** 模型对比结果：每个模型一项，失败的模型 ok=false 并带 error */
public record CompareResp(String question, List<Item> results) {

    public record Item(String providerCode, String providerName, String modelName, boolean ok, String content,
                       Integer promptTokens, Integer completionTokens, BigDecimal cost, long costMs,
                       boolean switched, String error) {

        public static Item fail(String code, String name, String error) {
            return new Item(code, name, null, false, null, null, null, BigDecimal.ZERO, 0, false, error);
        }
    }
}
