package com.smartportal.module.model.spi;

import java.util.List;

/** 一次对话请求（已解析到具体供应商） */
public record ChatRequest(List<ChatMessage> messages, Double temperature, Integer maxTokens) {
}
