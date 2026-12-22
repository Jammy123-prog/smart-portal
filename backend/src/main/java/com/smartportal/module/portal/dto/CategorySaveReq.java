package com.smartportal.module.portal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CategorySaveReq {

    private Long id;

    @NotBlank(message = "分类编码不能为空")
    @Pattern(regexp = "^[a-z0-9_-]{2,32}$", message = "编码为 2-32 位小写字母、数字、- 或 _")
    private String code;

    @NotBlank(message = "分类名称不能为空")
    @Size(max = 32, message = "分类名称最长 32 字")
    private String name;

    @Size(max = 200, message = "描述最长 200 字")
    private String description;

    private Integer sort;

    private Integer status;
}
