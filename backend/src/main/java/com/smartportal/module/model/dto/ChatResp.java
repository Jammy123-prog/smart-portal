package com.smartportal.module.model.dto;

import com.smartportal.module.model.spi.ChatMessage;
import lombok.Data;

import java.util.List;

@Data
public class ChatResp {

    private Long conversationId;

    private String title;

    /** 本次对话选定的供应商 code；发生故障降级时回答来自备用模型 */
    private String providerCode;

    /** 实际生成回答的供应商 code */
    private String usedProviderCode;

    /** 是否因主模型调用失败而切换到了备用模型 */
    private Boolean switched;

    /** 所属智能体 id */
    private Long agentId;

    private ChatMessage reply;

    private Integer promptTokens;

    private Integer completionTokens;

    public static ChatResp of(Long conversationId, String title, String providerCode, ChatMessage reply,
                              Integer pt, Integer ct) {
        ChatResp r = new ChatResp();
        r.conversationId = conversationId;
        r.title = title;
        r.providerCode = providerCode;
        r.usedProviderCode = providerCode;
        r.switched = false;
        r.reply = reply;
        r.promptTokens = pt;
        r.completionTokens = ct;
        return r;
    }

    public record History(Long conversationId, String title, String providerCode, Long agentId,
                          List<ChatMessage> messages) {
    }
}
