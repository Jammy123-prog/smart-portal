package com.smartportal.module.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 模型对比请求 */
public record CompareReq(
        @Size(min = 2, max = 4, message = "请选择 2 到 4 个模型进行对比")
        List<String> providerCodes,
        @NotBlank(message = "问题内容不能为空")
        @Size(max = 4000, message = "单个问题最长 4000 字")
        String content,
        Double temperature) {
}
