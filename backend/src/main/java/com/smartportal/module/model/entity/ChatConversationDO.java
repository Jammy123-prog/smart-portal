package com.smartportal.module.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("chat_conversation")
public class ChatConversationDO extends BaseEntity {

    private Long userId;

    private String title;

    /** 使用的供应商 code */
    private String providerCode;

    /** 所属智能体，为空表示普通对话 */
    private Long agentId;
}
