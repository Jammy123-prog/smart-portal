package com.smartportal.security;

import com.smartportal.common.R;
import com.smartportal.config.PortalProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "用户管理")
@RestController
@RequestMapping("/api/users")
@RequireAdmin
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(summary = "用户列表")
    @GetMapping
    public R<List<UserDO>> list() {
        return R.ok(userService.list());
    }

    @Operation(summary = "创建用户")
    @PostMapping
    public R<AuthResponse.UserInfo> create(@Valid @RequestBody UserRequests.Create req) {
        return R.ok(userService.create(req));
    }

    @Operation(summary = "修改昵称 / 角色 / 状态")
    @PutMapping
    public R<Void> update(@Valid @RequestBody UserRequests.Update req) {
        userService.update(req);
        return R.ok();
    }

    @Operation(summary = "重置密码")
    @PutMapping("/password")
    public R<Void> resetPassword(@Valid @RequestBody UserRequests.ResetPassword req) {
        userService.resetPassword(req);
        return R.ok();
    }

    @Operation(summary = "删除用户")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return R.ok();
    }
}
