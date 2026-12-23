package com.smartportal.module.pm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 审批事项 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pm_approval")
public class PmApprovalDO extends PmChildDO {

    private String title;

    /** 审批领导 */
    private String approver;

    private LocalDate submitDate;

    /** pending 审批中 / approved 已通过 / rejected 已驳回 */
    private String status;

    private LocalDate resultDate;

    private String remark;
}
