package com.smartportal.module.portal.controller;

import com.smartportal.common.R;
import com.smartportal.module.portal.entity.NoticeDO;
import com.smartportal.module.portal.service.NotificationService;
import com.smartportal.module.portal.service.NoticeService;
import com.smartportal.security.RequireAdmin;
import com.smartportal.security.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import java.util.Map;

/** 通知中心与管理员公告 */
@Tag(name = "通知中心")
@RestController
@RequestMapping("/api/portal")
@RequiredArgsConstructor
public class NoticeController {

    private final NotificationService notificationService;
    private final NoticeService noticeService;

    @Operation(summary = "我的通知（公告、费用预警、应用异常）")
    @GetMapping("/notifications")
    public R<NotificationService.Feed> notifications() {
        return R.ok(notificationService.feed(UserContextHolder.getUserId()));
    }

    @Operation(summary = "把指定的公告标记为已读")
    @PostMapping("/notifications/read")
    public R<Void> read(@RequestBody(required = false) Map<String, List<Long>> body) {
        noticeService.markRead(UserContextHolder.getUserId(), body == null ? null : body.get("ids"));
        return R.ok();
    }

    @Operation(summary = "全部公告标记为已读")
    @PostMapping("/notifications/read-all")
    public R<Map<String, Integer>> readAll() {
        return R.ok(Map.of("read", noticeService.markAllRead(UserContextHolder.getUserId())));
    }

    @Operation(summary = "发布公告")
    @RequireAdmin
    @PostMapping("/notices")
    public R<NoticeDO> publish(@RequestBody NoticeService.NoticeReq req) {
        return R.ok(noticeService.publish(UserContextHolder.getUserId(), req));
    }

    @Operation(summary = "全部公告（含已撤下）")
    @RequireAdmin
    @GetMapping("/notices")
    public R<List<NoticeService.NoticeItem>> all() {
        return R.ok(noticeService.all());
    }

    @Operation(summary = "发布或撤下公告")
    @RequireAdmin
    @PutMapping("/notices/{id}/status")
    public R<Void> status(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        Integer status = body == null ? null : body.get("status");
        noticeService.setStatus(id, status != null && status == 1 ? 1 : 0);
        return R.ok();
    }

    @Operation(summary = "删除公告")
    @RequireAdmin
    @DeleteMapping("/notices/{id}")
    public R<Void> delete(@PathVariable Long id) {
        noticeService.delete(id);
        return R.ok();
    }
}
