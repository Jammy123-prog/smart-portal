package com.smartportal.module.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 已生成的周报；content 为 Markdown，可编辑后再导出为 Word */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_report")
public class ReportDO extends BaseEntity {

    private Long userId;

    private String title;

    private LocalDate startDate;

    private LocalDate endDate;

    private String providerCode;

    private String providerName;

    private String templateName;

    /** 生成时的附加要求 */
    private String requirements;

    /** 生成时使用的工作记录条数 */
    private Integer logCount;

    private String content;
}
