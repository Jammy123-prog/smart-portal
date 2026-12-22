package com.smartportal.module.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 用户的 Word 周报模板（每个用户保留一份，保存原文件） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_report_template")
public class ReportTemplateDO extends BaseEntity {

    private Long userId;

    private String fileName;

    private Integer size;

    /** 从模板中提取的文字大纲（标题层级与示例文字），生成时提供给模型参考 */
    private String outline;

    /** 模板文件内容 */
    private byte[] content;
}
