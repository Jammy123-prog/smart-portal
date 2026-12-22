package com.smartportal.module.portal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AppSaveReq {

    private Long id;

    @NotNull(message = "必须选择分类")
    private Long categoryId;

    @NotBlank(message = "应用名称不能为空")
    @Size(max = 32, message = "应用名称最长 32 字")
    private String name;

    @NotBlank(message = "跳转地址不能为空")
    @Size(max = 500, message = "地址最长 500 字")
    private String url;

    @Size(max = 500, message = "图标地址最长 500 字")
    private String icon;

    @Pattern(regexp = "^$|^#[0-9a-fA-F]{6}$", message = "图标背景色须为 #RRGGBB")
    private String iconBg;

    @Size(max = 200, message = "描述最长 200 字")
    private String description;

    /** BLANK=新窗口 | IFRAME=站内嵌入 | INTERNAL=门户内的页面（url 为站内路径） */
    @Pattern(regexp = "^$|BLANK|IFRAME|INTERNAL", message = "打开方式仅支持 BLANK / IFRAME / INTERNAL")
    private String openMode;

    private Integer sort;

    private Integer status;
}
