package com.smartportal.module.portal.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 用户在某个分组内手动排列的应用顺序（物理删除，避免唯一键与逻辑删除冲突） */
@Data
@TableName("portal_user_app_sort")
public class UserAppSortDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long appId;

    /** 越小越靠前 */
    private Integer sortNo;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
