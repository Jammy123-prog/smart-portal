package com.smartportal.module.model.dto;

import com.smartportal.module.model.spi.ChatMessage;
import lombok.Data;

import java.util.List;

@Data
public class ChatResp {

    private Long conversationId;

    private String title;

    private String providerCode;

    private ChatMessage reply;

    private Integer promptTokens;

    private Integer completionTokens;

    public static ChatResp of(Long conversationId, String title, String providerCode, ChatMessage reply,
                              Integer pt, Integer ct) {
        ChatResp r = new ChatResp();
        r.conversationId = conversationId;
        r.title = title;
        r.providerCode = providerCode;
        r.reply = reply;
        r.promptTokens = pt;
        r.completionTokens = ct;
        return r;
    }

    public record History(Long conversationId, String title, String providerCode, List<ChatMessage> messages) {
    }
}
