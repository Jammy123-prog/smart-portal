package com.smartportal.module.portal.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 用户工作台上的小组件；config 为该小组件的配置（JSON） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_widget")
public class WidgetDO extends BaseEntity {

    private Long userId;

    /** todo 待办 / note 快捷笔记 / usage 用量概览 / briefing AI 今日简报 */
    private String type;

    private Integer sort;

    private String config;
}
