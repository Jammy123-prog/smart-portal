package com.smartportal.module.model.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.dto.ChatReq;
import com.smartportal.module.model.dto.ChatResp;
import com.smartportal.module.model.entity.AgentDO;
import com.smartportal.module.model.entity.ChatConversationDO;
import com.smartportal.module.model.entity.ChatMessageDO;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.mapper.ChatConversationMapper;
import com.smartportal.module.model.mapper.ChatMessageMapper;
import com.smartportal.module.model.spi.ChatMessage;
import com.smartportal.module.model.spi.ChatModelClientFactory;
import com.smartportal.module.model.spi.ChatRequest;
import com.smartportal.module.model.spi.ChatResult;
import com.smartportal.module.model.spi.StreamListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

@Service
@RequiredArgsConstructor
public class ChatService {

    private static final String SCENE_CHAT = "CHAT";
    private static final String SCENE_AGENT = "AGENT";
    private static final int TITLE_LEN = 20;
    /** 带入模型的最大历史消息条数，避免长对话超出上下文窗口 */
    private static final int MAX_HISTORY = 30;

    private final ModelProviderService providerService;
    private final AgentService agentService;
    private final QuotaService quotaService;
    private final UsageLogger usageLogger;
    private final ChatModelClientFactory clientFactory;
    private final ChatConversationMapper conversationMapper;
    private final ChatMessageMapper messageMapper;

    /** 一次调用的结果：实际使用的供应商、模型返回内容、耗时、是否发生了故障降级 */
    public record Outcome(ModelProviderDO provider, ChatResult result, long costMs, boolean switched) {
    }

    /** 本次请求使用的模型与设定 */
    private record Target(ModelProviderDO provider, String systemPrompt, Double temperature, String scene) {
    }

    /** 同步对话 */
    public ChatResp chat(Long userId, ChatReq req) {
        Prepared p = prepare(userId, req);
        List<ChatMessage> history = loadMessages(p.conv().getId());
        history.add(userMessage(req));

        Outcome o = callWithFallback(userId, p.target(), history);
        messageMapper.insert(message(p.conv().getId(), ChatMessage.USER, storedContent(req), null));
        ChatMessage reply = ChatMessage.assistant(o.result().content());
        messageMapper.insert(message(p.conv().getId(), ChatMessage.ASSISTANT, reply.content(), o.result().completionTokens()));
        return resp(p.conv(), p.target(), o, reply, p.agentId());
    }

    /** 流式对话：每收到一段增量调用 onDelta，阻塞直到流结束并返回完整结果 */
    public ChatResp chatStream(Long userId, ChatReq req, Consumer<String> onDelta, Runnable onReset) {
        Prepared p = prepare(userId, req);
        List<ChatMessage> history = loadMessages(p.conv().getId());
        history.add(userMessage(req));
        ChatMessageDO userMsg = message(p.conv().getId(), ChatMessage.USER, storedContent(req), null);
        messageMapper.insert(userMsg);

        try {
            Outcome o = streamWithFallback(userId, p.target(), history, onDelta, onReset);
            ChatMessage reply = ChatMessage.assistant(o.result().content());
            messageMapper.insert(message(p.conv().getId(), ChatMessage.ASSISTANT, reply.content(), null));
            return resp(p.conv(), p.target(), o, reply, p.agentId());
        } catch (RuntimeException e) {
            // 全部模型都失败：移除刚写入的用户消息，避免会话里留下一条没有回答的提问
            messageMapper.deleteById(userMsg.getId());
            throw e;
        }
    }

    /** 模型对比、指令栏等场景使用：不带会话上下文，直接发给指定供应商；全部失败时抛出业务异常 */
    public Outcome callWithFallback(Long userId, ModelProviderDO provider, String systemPrompt,
                                    List<ChatMessage> messages, Double temperature, String scene) {
        return callWithFallback(userId, new Target(provider, systemPrompt, temperature, scene), messages);
    }

    public List<ChatConversationDO> conversations(Long userId) {
        return conversationMapper.selectList(Wrappers.<ChatConversationDO>lambdaQuery()
                .eq(ChatConversationDO::getUserId, userId)
                .orderByDesc(ChatConversationDO::getUpdateTime));
    }

    public ChatResp.History history(Long userId, Long conversationId) {
        ChatConversationDO conv = requireOwn(userId, conversationId);
        return new ChatResp.History(conv.getId(), conv.getTitle(), conv.getProviderCode(), conv.getAgentId(),
                loadMessages(conv.getId()));
    }

    public void rename(Long userId, Long conversationId, String title) {
        ChatConversationDO conv = requireOwn(userId, conversationId);
        conv.setTitle(title.length() > 64 ? title.substring(0, 64) : title);
        conversationMapper.updateById(conv);
    }

    @Transactional
    public void deleteConversation(Long userId, Long conversationId) {
        ChatConversationDO conv = requireOwn(userId, conversationId);
        messageMapper.delete(Wrappers.<ChatMessageDO>lambdaQuery().eq(ChatMessageDO::getConversationId, conv.getId()));
        conversationMapper.deleteById(conv.getId());
    }

    @Transactional
    public void clearConversations(Long userId) {
        List<Long> ids = conversationMapper.selectList(Wrappers.<ChatConversationDO>lambdaQuery()
                        .eq(ChatConversationDO::getUserId, userId))
                .stream().map(ChatConversationDO::getId).toList();
        if (ids.isEmpty()) {
            return;
        }
        messageMapper.delete(Wrappers.<ChatMessageDO>lambdaQuery().in(ChatMessageDO::getConversationId, ids));
        conversationMapper.deleteByIds(ids);
    }

    // ---------- 图片 ----------

    /** 单张图片 data URL 的最大长度（约对应 1.5MB 图片） */
    private static final int IMAGE_MAX_CHARS = 2_000_000;
    private static final java.util.regex.Pattern IMAGE = java.util.regex.Pattern
            .compile("data:image/(png|jpe?g|webp|gif);base64,[A-Za-z0-9+/=]+");

    /** 带图片的消息只能发给开启了「支持图片输入」的供应商 */
    private static void requireVision(ModelProviderDO p, List<String> images) {
        if (images == null || images.isEmpty()) {
            return;
        }
        if (p.getVision() == null || p.getVision() != 1) {
            throw new BusinessException(ErrorCode.MODEL_NO_VISION,
                    "「" + p.getName() + "」未开启图片输入，请让管理员在模型管理中勾选“支持图片输入”");
        }
        for (String img : images) {
            if (img == null || img.length() > IMAGE_MAX_CHARS || !IMAGE.matcher(img).matches()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "图片格式无效：仅支持 PNG / JPG / WebP / GIF，单张不超过 1.5MB");
            }
        }
    }

    /** 发给模型的消息：文字加图片 */
    private static ChatMessage userMessage(ChatReq req) {
        return req.getImages() == null || req.getImages().isEmpty()
                ? ChatMessage.user(req.getContent())
                : ChatMessage.user(req.getContent(), List.copyOf(req.getImages()));
    }

    /** 保存到会话里的内容：图片不保存，只留下张数标记 */
    private static String storedContent(ChatReq req) {
        int n = req.getImages() == null ? 0 : req.getImages().size();
        return n == 0 ? req.getContent() : req.getContent() + "\n\n[图片 ×" + n + "]";
    }

    // ---------- 内部 ----------

    private ChatResp resp(ChatConversationDO conv, Target t, Outcome o, ChatMessage reply, Long agentId) {
        ChatResp r = ChatResp.of(conv.getId(), conv.getTitle(), t.provider().getCode(), reply,
                o.result().promptTokens(), o.result().completionTokens());
        r.setUsedProviderCode(o.provider().getCode());
        r.setSwitched(o.switched());
        r.setAgentId(agentId);
        return r;
    }

    /** 已有的会话及其所属智能体 */
    private record Prepared(ChatConversationDO conv, Target target, Long agentId) {
    }

    /** 确定本次请求使用的会话、智能体、供应商、系统提示词与温度（智能体优先） */
    private Prepared prepare(Long userId, ChatReq req) {
        ChatConversationDO conv = req.getConversationId() == null ? null : requireOwn(userId, req.getConversationId());
        // 请求未指定智能体时沿用会话原有的智能体，保证同一段对话的角色设定保持一致
        Long agentId = req.getAgentId() != null ? req.getAgentId() : (conv == null ? null : conv.getAgentId());
        Target t = target(agentId, req.getProviderCode(), req.getTemperature());
        requireVision(t.provider(), req.getImages());
        quotaService.assertAllowed(t.provider());
        if (conv == null) {
            conv = new ChatConversationDO();
            conv.setUserId(userId);
            conv.setTitle(req.getContent().length() > TITLE_LEN ? req.getContent().substring(0, TITLE_LEN) + "…" : req.getContent());
            conv.setProviderCode(t.provider().getCode());
            conv.setAgentId(agentId);
            conversationMapper.insert(conv);
        } else if (!java.util.Objects.equals(agentId, conv.getAgentId())) {
            conv.setAgentId(agentId);
            conversationMapper.updateById(conv);
        }
        return new Prepared(conv, t, agentId);
    }

    /** 解析智能体对应的供应商、系统提示词与温度 */
    private Target target(Long agentId, String providerCode, Double temperature) {
        if (agentId == null) {
            ModelProviderDO p = providerService.resolve(providerCode);
            return new Target(p, p.getSystemPrompt(), temperature, SCENE_CHAT);
        }
        AgentDO a = agentService.requireEnabled(agentId);
        ModelProviderDO p = agentService.providerOf(a);
        String prompt = p.getSystemPrompt() == null || p.getSystemPrompt().isBlank()
                ? a.getSystemPrompt()
                : a.getSystemPrompt() + "\n\n" + p.getSystemPrompt();
        Double temp = temperature != null ? temperature : a.getTemperature();
        return new Target(p, prompt, temp, SCENE_AGENT);
    }

    private Outcome callWithFallback(Long userId, Target t, List<ChatMessage> history) {
        long start = System.currentTimeMillis();
        try {
            ChatResult result = call(t.provider(), t, history);
            long cost = System.currentTimeMillis() - start;
            usageLogger.log(userId, t.provider(), result.promptTokens(), result.completionTokens(), null,
                    result.content(), cost, true, null, t.scene());
            return new Outcome(t.provider(), result, cost, false);
        } catch (BusinessException e) {
            usageLogger.log(userId, t.provider(), null, null, null, "", System.currentTimeMillis() - start,
                    false, e.getMessage(), t.scene());
            ModelProviderDO fb = providerService.fallbackOf(t.provider());
            if (fb == null) {
                throw e;
            }
            return callBackup(userId, fb, t, history);
        }
    }

    private Outcome callBackup(Long userId, ModelProviderDO fb, Target t, List<ChatMessage> history) {
        long start = System.currentTimeMillis();
        try {
            ChatResult result = call(fb, t, history);
            long cost = System.currentTimeMillis() - start;
            usageLogger.log(userId, fb, result.promptTokens(), result.completionTokens(), null, result.content(),
                    cost, true, null, t.scene());
            return new Outcome(fb, result, cost, true);
        } catch (BusinessException e) {
            usageLogger.log(userId, fb, null, null, null, "", System.currentTimeMillis() - start, false,
                    e.getMessage(), t.scene());
            throw e;
        }
    }

    private ChatResult call(ModelProviderDO p, Target t, List<ChatMessage> history) {
        return clientFactory.get(p.getType()).chat(p,
                new ChatRequest(withSystem(t.systemPrompt(), history), temperature(p, t.temperature()), p.getMaxTokens()));
    }

    private Outcome streamWithFallback(Long userId, Target t, List<ChatMessage> history,
                                      Consumer<String> onDelta, Runnable onReset) {
        long start = System.currentTimeMillis();
        StreamOut out = streamOnce(t.provider(), t, history, onDelta);
        if (out.error() == null) {
            long cost = System.currentTimeMillis() - start;
            ChatResult result = out.result();
            usageLogger.log(userId, t.provider(), null, null, UsageLogger.join(history), result.content(),
                    cost, true, null, t.scene());
            return new Outcome(t.provider(), result, cost, false);
        }
        BusinessException first = toBusiness(out.error());
        usageLogger.log(userId, t.provider(), null, null, null, "", System.currentTimeMillis() - start,
                false, first.getMessage(), t.scene());
        ModelProviderDO fb = providerService.fallbackOf(t.provider());
        if (fb == null) {
            throw first;
        }
        // 主模型可能已经输出了一部分内容，通知前端清空后再输出备用模型的结果
        onReset.run();
        long start2 = System.currentTimeMillis();
        StreamOut out2 = streamOnce(fb, t, history, onDelta);
        if (out2.error() != null) {
            BusinessException second = toBusiness(out2.error());
            usageLogger.log(userId, fb, null, null, null, "", System.currentTimeMillis() - start2, false,
                    second.getMessage(), t.scene());
            throw second;
        }
        long cost = System.currentTimeMillis() - start2;
        usageLogger.log(userId, fb, null, null, UsageLogger.join(history), out2.result().content(),
                cost, true, null, t.scene());
        return new Outcome(fb, out2.result(), cost, true);
    }

    private record StreamOut(ChatResult result, Throwable error) {
    }

    private StreamOut streamOnce(ModelProviderDO provider, Target t, List<ChatMessage> history, Consumer<String> onDelta) {
        StringBuilder full = new StringBuilder();
        AtomicReference<Throwable> error = new AtomicReference<>();
        clientFactory.get(provider.getType()).chatStream(provider,
                new ChatRequest(withSystem(t.systemPrompt(), history), temperature(provider, t.temperature()), provider.getMaxTokens()),
                new StreamListener() {
                    @Override
                    public void onDelta(String delta) {
                        full.append(delta);
                        onDelta.accept(delta);
                    }

                    @Override
                    public void onComplete(ChatResult result) {
                        if (full.isEmpty() && result.content() != null) {
                            full.append(result.content());
                        }
                    }

                    @Override
                    public void onError(Throwable t) {
                        error.set(t);
                    }
                });
        return error.get() == null ? new StreamOut(new ChatResult(full.toString(), null, null, "stop"), null)
                : new StreamOut(null, error.get());
    }

    private static BusinessException toBusiness(Throwable t) {
        return t instanceof BusinessException b ? b : new BusinessException(ErrorCode.MODEL_CALL_FAILED, t.getMessage());
    }

    /** 系统提示词置于最前 */
    private static List<ChatMessage> withSystem(String systemPrompt, List<ChatMessage> history) {
        if (systemPrompt == null || systemPrompt.isBlank()) {
            return history;
        }
        List<ChatMessage> out = new ArrayList<>(history.size() + 1);
        out.add(ChatMessage.system(systemPrompt));
        out.addAll(history);
        return out;
    }

    private static Double temperature(ModelProviderDO p, Double override) {
        return override != null ? override : p.getTemperature();
    }

    private ChatConversationDO requireOwn(Long userId, Long conversationId) {
        ChatConversationDO conv = conversationId == null ? null : conversationMapper.selectById(conversationId);
        if (conv == null || !conv.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会话不存在");
        }
        return conv;
    }

    private List<ChatMessage> loadMessages(Long conversationId) {
        List<ChatMessage> list = messageMapper.selectList(Wrappers.<ChatMessageDO>lambdaQuery()
                        .eq(ChatMessageDO::getConversationId, conversationId)
                        .orderByAsc(ChatMessageDO::getId))
                .stream().map(m -> new ChatMessage(m.getRole(), m.getContent())).toList();
        if (list.size() > MAX_HISTORY) {
            list = list.subList(list.size() - MAX_HISTORY, list.size());
        }
        return new ArrayList<>(list);
    }

    private static ChatMessageDO message(Long convId, String role, String content, Integer tokens) {
        ChatMessageDO m = new ChatMessageDO();
        m.setConversationId(convId);
        m.setRole(role);
        m.setContent(content);
        m.setTokens(tokens);
        return m;
    }
}
