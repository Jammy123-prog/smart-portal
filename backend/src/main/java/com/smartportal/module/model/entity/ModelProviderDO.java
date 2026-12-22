package com.smartportal.module.model.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("model_provider")
public class ModelProviderDO extends BaseEntity {

    /** 每日费用上限的两种处理方式 */
    public static final String ACTION_WARN = "WARN";
    public static final String ACTION_BLOCK = "BLOCK";

    /** 唯一标识，如 deepseek / qwen / ollama */
    private String code;

    private String name;

    /** 供应商协议类型，对应 ChatModelClient.type()：OPENAI_COMPAT / OLLAMA */
    private String type;

    /** 接口根地址，如 https://api.deepseek.com/v1 */
    private String baseUrl;

    /** 访问密钥（返回前端时脱敏） */
    private String apiKey;

    /** 默认模型名，如 deepseek-chat */
    private String modelName;

    /** 系统提示词（角色设定），可为空 */
    private String systemPrompt;

    private Double temperature;

    private Integer maxTokens;

    private Integer timeoutSeconds;

    /** 1=启用 0=停用 */
    private Integer enabled;

    /** 是否默认供应商 */
    private Integer isDefault;

    private Integer sort;

    private String remark;

    /** 主模型调用失败时切换到的备用供应商 */
    private Long fallbackId;

    /** 输入单价：元 / 千 token */
    private BigDecimal inputPrice;

    /** 输出单价：元 / 千 token */
    private BigDecimal outputPrice;

    /** 每日费用上限（元），为空表示不限制 */
    private BigDecimal dailyLimit;

    /** 超过每日上限后的处理：WARN 仅提醒 / BLOCK 停止调用 */
    private String limitAction;

    /** 1=模型支持图片输入（截图提问） */
    private Integer vision;

    /** 今日已产生费用（元），返回前端时填充 */
    @TableField(exist = false)
    private BigDecimal todayCost;

    /** 今日是否已被上限阻止调用 */
    @TableField(exist = false)
    private Boolean blocked;
}
