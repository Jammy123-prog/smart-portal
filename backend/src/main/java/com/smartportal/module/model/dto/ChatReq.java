package com.smartportal.module.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ChatReq {

    /** 供应商 code，为空则使用默认供应商 */
    private String providerCode;

    /** 会话 id，为空则新建会话 */
    private Long conversationId;

    @NotBlank(message = "消息内容不能为空")
    @Size(max = 8000, message = "单条消息最长 8000 字")
    private String content;

    /** 温度覆盖，为空则使用供应商默认值 */
    private Double temperature;
}
