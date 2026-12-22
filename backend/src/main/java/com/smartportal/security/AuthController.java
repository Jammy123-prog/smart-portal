package com.smartportal.security;

import com.smartportal.common.R;
import com.smartportal.config.PortalProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "认证与个人资料")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;
    private final PortalProperties props;

    @Operation(summary = "登录")
    @PostMapping("/login")
    public R<AuthResponse> login(@Valid @RequestBody LoginRequest req) {
        return R.ok(userService.login(req));
    }

    @Operation(summary = "当前用户")
    @GetMapping("/me")
    public R<AuthResponse.UserInfo> me() {
        return R.ok(userService.currentUser(UserContextHolder.getUserId()));
    }

    @Operation(summary = "修改本人昵称 / 密码")
    @PutMapping("/profile")
    public R<AuthResponse.UserInfo> profile(@Valid @RequestBody UserRequests.Profile req) {
        userService.updateProfile(UserContextHolder.getUserId(), req);
        return R.ok(userService.currentUser(UserContextHolder.getUserId()));
    }

    @Operation(summary = "站点信息（免登录）")
    @GetMapping("/site")
    public R<SiteInfo> site() {
        return R.ok(new SiteInfo(props.getBrand()));
    }

    public record SiteInfo(String brand) {
    }
}
