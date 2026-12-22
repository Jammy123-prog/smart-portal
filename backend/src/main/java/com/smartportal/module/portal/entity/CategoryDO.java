package com.smartportal.module.portal.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_category")
public class CategoryDO extends BaseEntity {

    /** 编码，如 personal / company / ai */
    private String code;

    private String name;

    private String description;

    private Integer sort;

    /** 1=启用 0=停用 */
    private Integer status;
}
