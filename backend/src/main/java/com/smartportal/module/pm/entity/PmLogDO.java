package com.smartportal.module.pm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 进展记录：某天的一条进展，可以同时更新项目进度 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pm_log")
public class PmLogDO extends PmChildDO {

    private LocalDate workDate;

    private String content;

    /** 这条进展对应的进度，未填写时为空 */
    private Integer progress;
}
