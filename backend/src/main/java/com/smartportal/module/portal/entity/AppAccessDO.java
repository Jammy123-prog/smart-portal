package com.smartportal.module.portal.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("portal_app_access")
public class AppAccessDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long appId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
