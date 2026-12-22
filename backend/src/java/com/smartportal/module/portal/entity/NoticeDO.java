package com.smartportal.module.portal.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 管理员发布的公告；status 为 1 时对所有人可见 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_notice")
public class NoticeDO extends BaseEntity {

    /** info / success / warning / danger */
    private String title;

    private String content;

    private String level;

    /** 点击公告后跳转的门户路径（如 /report）或网址 */
    private String link;

    /** 1=发布中 0=已撤下 */
    private Integer status;

    private Long createBy;

    /** 当前用户是否已读（返回前端时填充） */
    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    private Boolean read;

    /** 发布人名称（返回前端时填充） */
    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    private String createByName;

    @com.fasterxml.jackson.annotation.JsonIgnore
    private Boolean deleted;
}
