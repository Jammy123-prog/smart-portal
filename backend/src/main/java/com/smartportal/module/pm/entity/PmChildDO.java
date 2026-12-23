package com.smartportal.module.pm.entity;

import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 项目下各类明细的公共部分：所属项目 */
@Data
@EqualsAndHashCode(callSuper = true)
public abstract class PmChildDO extends BaseEntity {

    private Long projectId;
}
