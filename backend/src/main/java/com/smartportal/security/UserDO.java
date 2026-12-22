package com.smartportal.security;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class UserDO extends BaseEntity {

    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_USER = "user";

    private String username;

    private String password;

    private String nickname;

    private String avatar;

    /** admin | user */
    private String role;

    /** 1=启用 0=禁用 */
    private Integer status;

    /** 最近一次登录时间 */
    private java.time.LocalDateTime loginTime;

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }
}
