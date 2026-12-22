package com.smartportal.security;

public record AuthResponse(String token, UserInfo user) {

    public record UserInfo(Long id, String username, String nickname, String avatar, String role) {

        public static UserInfo of(UserDO u) {
            return new UserInfo(u.getId(), u.getUsername(), u.getNickname(), u.getAvatar(), u.getRole());
        }
    }
}
