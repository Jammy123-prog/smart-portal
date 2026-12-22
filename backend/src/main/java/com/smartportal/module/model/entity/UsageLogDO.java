package com.smartportal.module.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("model_usage_log")
public class UsageLogDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String providerCode;

    private String modelName;

    private Integer promptTokens;

    private Integer completionTokens;

    private Integer costMs;

    private Integer success;

    private String errorMsg;

    /** 本次调用的费用（元），按供应商单价计算 */
    private BigDecimal cost;

    /** 调用场景：CHAT 对话 / COMPARE 模型对比 / AGENT 智能体 / COMMAND 指令栏 / TEST 连接测试 */
    private String scene;

    /** 1 表示 token 数为估算值（流式响应不返回用量） */
    private Integer estimated;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
