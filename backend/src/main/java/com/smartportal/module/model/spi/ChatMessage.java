package com.smartportal.module.model.spi;

import java.util.List;

/** 与供应商无关的对话消息；images 为随消息发送的图片（data URL），仅用户消息可能带有 */
public record ChatMessage(String role, String content, List<String> images) {

    public static final String SYSTEM = "system";
    public static final String USER = "user";
    public static final String ASSISTANT = "assistant";

    public ChatMessage(String role, String content) {
        this(role, content, List.of());
    }

    public static ChatMessage system(String content) {
        return new ChatMessage(SYSTEM, content);
    }

    public static ChatMessage user(String content) {
        return new ChatMessage(USER, content);
    }

    public static ChatMessage user(String content, List<String> images) {
        return new ChatMessage(USER, content, images == null ? List.of() : images);
    }

    public static ChatMessage assistant(String content) {
        return new ChatMessage(ASSISTANT, content);
    }

    public boolean hasImages() {
        return images != null && !images.isEmpty();
    }
}
