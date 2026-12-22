package com.smartportal.module.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class ChatReq {

    /** 供应商 code，为空则使用默认供应商；使用智能体时以智能体的设置为准 */
    private String providerCode;

    /** 会话 id，为空则新建会话 */
    private Long conversationId;

    /** 智能体 id，为空表示普通对话 */
    private Long agentId;

    @NotBlank(message = "消息内容不能为空")
    @Size(max = 8000, message = "单条消息最长 8000 字")
    private String content;

    /** 随消息发送的截图（data URL，最多 4 张），需要供应商开启「支持图片输入」 */
    @Size(max = 4, message = "单条消息最多 4 张图片")
    private List<String> images;

    /** 温度覆盖，为空则使用供应商（或智能体）的默认值 */
    private Double temperature;
}
