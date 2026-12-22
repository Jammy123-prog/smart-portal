package com.smartportal.module.model.spi;

/** 一次对话的完整结果 */
public record ChatResult(String content, Integer promptTokens, Integer completionTokens, String finishReason) {

    public static ChatResult of(String content) {
        return new ChatResult(content, null, null, "stop");
    }
}
