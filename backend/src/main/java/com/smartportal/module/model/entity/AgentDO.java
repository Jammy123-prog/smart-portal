package com.smartportal.module.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 智能体：预设了角色设定与模型的对话入口，在工作台中以图标展示 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("model_agent")
public class AgentDO extends BaseEntity {

    private String name;

    /** 图标图片地址，为空时显示首字母 */
    private String icon;

    private String iconBg;

    private String description;

    private String systemPrompt;

    /** 使用的供应商 code，为空则使用默认供应商 */
    private String providerCode;

    /** 为空则使用供应商默认值 */
    private Double temperature;

    private Integer sort;

    /** 1=启用 0=停用 */
    private Integer status;
}
