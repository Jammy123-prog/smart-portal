package com.smartportal.module.portal.controller;

import com.smartportal.common.R;
import com.smartportal.module.portal.service.FavoriteService;
import com.smartportal.security.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@Tag(name = "我的收藏")
@RestController
@RequestMapping("/api/portal/favorites")
@RequiredArgsConstructor
public class FavoriteController {

    private final FavoriteService favoriteService;

    @Operation(summary = "收藏的应用 id 列表")
    @GetMapping
    public R<List<Long>> list() {
        return R.ok(favoriteService.appIds(UserContextHolder.getUserId()));
    }

    @Operation(summary = "收藏 / 取消收藏")
    @PostMapping("/{appId}")
    public R<Map<String, Boolean>> toggle(@PathVariable Long appId) {
        return R.ok(Map.of("favorite", favoriteService.toggle(UserContextHolder.getUserId(), appId)));
    }

    @Operation(summary = "取消收藏")
    @DeleteMapping("/{appId}")
    public R<Void> remove(@PathVariable Long appId) {
        favoriteService.remove(UserContextHolder.getUserId(), appId);
        return R.ok();
    }
}
