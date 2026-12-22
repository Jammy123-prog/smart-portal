package com.smartportal.module.portal.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.smartportal.common.R;
import com.smartportal.module.portal.service.TodoService;
import com.smartportal.module.portal.service.WidgetService;
import com.smartportal.module.portal.service.WidgetService.WidgetReq;
import com.smartportal.module.portal.service.WidgetService.WidgetResp;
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

@Tag(name = "工作台小组件")
@RestController
@RequestMapping("/api/portal")
@RequiredArgsConstructor
public class WidgetController {

    private final WidgetService widgetService;
    private final TodoService todoService;

    @Operation(summary = "我的小组件")
    @GetMapping("/widgets")
    public R<List<WidgetResp>> widgets() {
        return R.ok(widgetService.list(UserContextHolder.getUserId()));
    }

    @Operation(summary = "整体保存我的小组件及顺序")
    @PutMapping("/widgets")
    public R<List<WidgetResp>> saveWidgets(@RequestBody List<WidgetReq> reqs) {
        return R.ok(widgetService.save(UserContextHolder.getUserId(), reqs));
    }

    @Operation(summary = "更新某个小组件的配置")
    @PutMapping("/widgets/{id}/config")
    public R<WidgetResp> updateConfig(@PathVariable Long id, @RequestBody JsonNode config) {
        return R.ok(widgetService.updateConfig(UserContextHolder.getUserId(), id, config));
    }

    @Operation(summary = "我的待办")
    @GetMapping("/todos")
    public R<List<com.smartportal.module.portal.entity.TodoDO>> todos() {
        return R.ok(todoService.list(UserContextHolder.getUserId()));
    }

    @Operation(summary = "新增待办")
    @PostMapping("/todos")
    public R<com.smartportal.module.portal.entity.TodoDO> addTodo(@RequestBody Map<String, String> body) {
        return R.ok(todoService.add(UserContextHolder.getUserId(), body.get("content")));
    }

    @Operation(summary = "修改待办（内容或完成状态）")
    @PutMapping("/todos/{id}")
    public R<com.smartportal.module.portal.entity.TodoDO> updateTodo(@PathVariable Long id, @RequestBody TodoUpdate body) {
        return R.ok(todoService.update(UserContextHolder.getUserId(), id, body.content(), body.done()));
    }

    public record TodoUpdate(String content, Integer done) {
    }

    @Operation(summary = "删除待办")
    @DeleteMapping("/todos/{id}")
    public R<Void> deleteTodo(@PathVariable Long id) {
        todoService.delete(UserContextHolder.getUserId(), id);
        return R.ok();
    }

    @Operation(summary = "清除已完成的待办")
    @DeleteMapping("/todos/done")
    public R<Map<String, Integer>> clearDone() {
        return R.ok(Map.of("cleared", todoService.clearDone(UserContextHolder.getUserId())));
    }
}
