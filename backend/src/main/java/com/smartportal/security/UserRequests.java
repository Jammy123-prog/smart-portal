package com.smartportal.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class UserRequests {

    private UserRequests() {
    }

    public record Create(
            @NotBlank(message = "用户名不能为空")
            @Pattern(regexp = "^[a-zA-Z0-9_]{3,32}$", message = "用户名为 3-32 位字母、数字或下划线")
            String username,
            @NotBlank(message = "密码不能为空")
            @Size(min = 6, max = 32, message = "密码长度 6-32 位")
            String password,
            @Size(max = 32, message = "昵称最长 32 字")
            String nickname,
            @Pattern(regexp = "^$|admin|user", message = "角色仅支持 admin / user")
            String role) {
    }

    public record Update(
            @NotNull(message = "用户 id 不能为空") Long id,
            @Size(max = 32, message = "昵称最长 32 字") String nickname,
            @Pattern(regexp = "^$|admin|user", message = "角色仅支持 admin / user") String role,
            Integer status) {
    }

    public record ResetPassword(
            @NotNull(message = "用户 id 不能为空") Long id,
            @NotBlank(message = "新密码不能为空")
            @Size(min = 6, max = 32, message = "密码长度 6-32 位") String newPassword) {
    }

    /** 本人修改资料：修改密码时需校验旧密码 */
    public record Profile(String nickname, String oldPassword, String newPassword) {
    }
}
