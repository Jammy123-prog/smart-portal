package com.smartportal.module.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AgentSaveReq {

    private Long id;

    @NotBlank(message = "智能体名称不能为空")
    @Size(max = 20, message = "名称最长 20 字")
    private String name;

    /** 图标图片地址，为空则显示名称首字母 */
    @Size(max = 500, message = "图标地址最长 500 字")
    private String icon;

    /** 首字母图标的背景色，如 #2f7cf6 */
    @Size(max = 7, message = "背景色应为 #RRGGBB 格式")
    private String iconBg;

    @Size(max = 200, message = "简介最长 200 字")
    private String description;

    @NotBlank(message = "角色设定不能为空")
    @Size(max = 2000, message = "角色设定最长 2000 字")
    private String systemPrompt;

    /** 使用的供应商 code，为空则使用默认供应商 */
    private String providerCode;

    private Double temperature;

    private Integer sort;

    /** 1=启用 0=停用 */
    private Integer status;
}
