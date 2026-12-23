package com.smartportal.module.pm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 节点（里程碑） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pm_milestone")
public class PmMilestoneDO extends PmChildDO {

    private String title;

    private LocalDate dueDate;

    /** pending 未完成 / done 已完成 */
    private String status;

    private LocalDate doneDate;
}
