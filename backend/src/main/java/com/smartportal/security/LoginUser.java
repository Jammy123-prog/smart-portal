package com.smartportal.security;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class LoginUser {

    private Long userId;

    private String username;

    private String role;

    public boolean isAdmin() {
        return UserDO.ROLE_ADMIN.equals(role);
    }
}
