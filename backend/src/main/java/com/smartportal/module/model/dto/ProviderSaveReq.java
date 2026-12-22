package com.smartportal.module.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class ProviderSaveReq {

    private Long id;

    @NotBlank(message = "供应商标识不能为空")
    @Pattern(regexp = "^[a-z0-9_-]{2,32}$", message = "标识为 2-32 位小写字母、数字、- 或 _")
    private String code;

    @NotBlank(message = "供应商名称不能为空")
    @Size(max = 32, message = "名称最长 32 字")
    private String name;

    @NotBlank(message = "协议类型不能为空")
    private String type;

    @NotBlank(message = "接口地址不能为空")
    @Size(max = 255, message = "接口地址最长 255 字")
    private String baseUrl;

    /** 密钥；为空或带脱敏占位符（如 sk-1******）表示保持不变 */
    private String apiKey;

    @NotBlank(message = "模型名称不能为空")
    @Size(max = 64, message = "模型名称最长 64 字")
    private String modelName;

    @Size(max = 2000, message = "系统提示词最长 2000 字")
    private String systemPrompt;

    private Double temperature;

    private Integer maxTokens;

    private Integer timeoutSeconds;

    private Integer enabled;

    private Integer isDefault;

    private Integer sort;

    private String remark;

    /** 主模型调用失败时切换到的备用供应商 */
    private Long fallbackId;

    /** 输入单价：元 / 千 token */
    private BigDecimal inputPrice;

    /** 输出单价：元 / 千 token */
    private BigDecimal outputPrice;

    /** 每日费用上限（元），为空或 0 表示不限制 */
    private BigDecimal dailyLimit;

    /** 超过每日上限后的处理：WARN 仅提醒 / BLOCK 停止调用 */
    private String limitAction;

    /** 1=模型支持图片输入（截图提问） */
    private Integer vision;
}
