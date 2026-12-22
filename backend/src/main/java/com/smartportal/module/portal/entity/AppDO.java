package com.smartportal.module.portal.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_app")
public class AppDO extends BaseEntity {

    private Long categoryId;

    private String name;

    /** 跳转地址（外部网址或站内路径） */
    private String url;

    /** 图标地址（上传后的 /uploads/... 路径，或任意 http 图片地址） */
    private String icon;

    /** 图标背景色（icon 为空时显示首字+背景色） */
    private String iconBg;

    private String description;

    /** BLANK=新窗口打开  IFRAME=站内嵌入 */
    private String openMode;

    private Integer sort;

    /** 1=启用 0=停用 */
    private Integer status;
}
