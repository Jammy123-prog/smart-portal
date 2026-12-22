package com.smartportal.module.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 工作记录：某一天写下的一条工作内容，同一天可以有多条 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_work_log")
public class WorkLogDO extends BaseEntity {

    private Long userId;

    private LocalDate workDate;

    private String content;

    /** 来源记录的编号：由待办带入时为待办 id，手工记录时为空 */
    private Long sourceId;
}
