package com.smartportal.module.model.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartportal.common.BusinessException;
import com.smartportal.common.R;
import com.smartportal.module.model.dto.ChatReq;
import com.smartportal.module.model.dto.ChatResp;
import com.smartportal.module.model.entity.ChatConversationDO;
import com.smartportal.module.model.service.ChatService;
import com.smartportal.security.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Tag(name = "AI 对话")
@RestController
@RequestMapping("/api/model")
@RequiredArgsConstructor
public class ChatController {

    /** 流式事件统一为 data:{"type":"delta|end|error", "data": ...} */
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final ExecutorService STREAM_POOL = Executors.newVirtualThreadPerTaskExecutor();

    private final ChatService chatService;

    @Operation(summary = "同步对话")
    @PostMapping("/chat")
    public R<ChatResp> chat(@Valid @RequestBody ChatReq req) {
        return R.ok(chatService.chat(UserContextHolder.getUserId(), req));
    }

    @Operation(summary = "流式对话（SSE）")
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@Valid @RequestBody ChatReq req) {
        Long userId = UserContextHolder.getUserId();
        SseEmitter emitter = new SseEmitter(0L);
        STREAM_POOL.execute(() -> {
            try {
                ChatResp resp = chatService.chatStream(userId, req, delta -> send(emitter, "delta", Map.of("content", delta)));
                send(emitter, "end", resp);
            } catch (BusinessException e) {
                send(emitter, "error", Map.of("code", e.getCode(), "msg", e.getMessage()));
            } catch (Exception e) {
                send(emitter, "error", Map.of("code", 500, "msg", "对话失败：" + e.getMessage()));
            } finally {
                emitter.complete();
            }
        });
        return emitter;
    }

    @Operation(summary = "会话列表")
    @GetMapping("/conversations")
    public R<List<ChatConversationDO>> conversations() {
        return R.ok(chatService.conversations(UserContextHolder.getUserId()));
    }

    @Operation(summary = "会话历史")
    @GetMapping("/conversations/{id}")
    public R<ChatResp.History> history(@PathVariable Long id) {
        return R.ok(chatService.history(UserContextHolder.getUserId(), id));
    }

    @Operation(summary = "重命名会话")
    @PutMapping("/conversations/{id}")
    public R<Void> rename(@PathVariable Long id, @RequestBody RenameReq req) {
        chatService.rename(UserContextHolder.getUserId(), id, req.title());
        return R.ok();
    }

    @Operation(summary = "删除会话")
    @DeleteMapping("/conversations/{id}")
    public R<Void> delete(@PathVariable Long id) {
        chatService.deleteConversation(UserContextHolder.getUserId(), id);
        return R.ok();
    }

    @Operation(summary = "清空全部会话")
    @DeleteMapping("/conversations")
    public R<Void> clear() {
        chatService.clearConversations(UserContextHolder.getUserId());
        return R.ok();
    }

    public record RenameReq(@NotBlank(message = "标题不能为空") @Size(max = 64, message = "标题最长 64 字") String title) {
    }

    private static void send(SseEmitter emitter, String type, Object payload) {
        try {
            Map<String, Object> frame = Map.of("type", type, "data", payload);
            emitter.send(SseEmitter.event().data(JSON.writeValueAsString(frame)));
        } catch (IOException | IllegalStateException e) {
            emitter.completeWithError(e);
        }
    }
}
