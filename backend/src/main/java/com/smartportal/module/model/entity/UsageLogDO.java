package com.smartportal.module.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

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

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
