package com.smartportal.module.pm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 一个项目：进度、到期时间、审批领导等，下挂进展、节点、卡点、资源与审批 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pm_project")
public class PmProjectDO extends BaseEntity {

    private Long userId;

    private String name;

    private String description;

    /** active 进行中 / paused 已暂停 / done 已完成 / closed 已终止 */
    private String status;

    /** high 高 / normal 普通 / low 低 */
    private String priority;

    /** 完成进度 0 - 100 */
    private Integer progress;

    private LocalDate startDate;

    private LocalDate dueDate;

    /** 默认审批领导，各审批事项可以单独指定 */
    private String leader;
}
