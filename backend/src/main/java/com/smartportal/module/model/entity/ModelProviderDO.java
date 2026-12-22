package com.smartportal.module.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("model_provider")
public class ModelProviderDO extends BaseEntity {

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
}
