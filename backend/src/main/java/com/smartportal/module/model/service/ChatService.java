package com.smartportal.module.model.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.dto.ChatReq;
import com.smartportal.module.model.dto.ChatResp;
import com.smartportal.module.model.entity.ChatConversationDO;
import com.smartportal.module.model.entity.ChatMessageDO;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.entity.UsageLogDO;
import com.smartportal.module.model.mapper.ChatConversationMapper;
import com.smartportal.module.model.mapper.ChatMessageMapper;
import com.smartportal.module.model.mapper.UsageLogMapper;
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

    private static final int TITLE_LEN = 20;
    private static final int ERROR_LEN = 480;
    /** 带入模型的最大历史消息条数，避免长对话超出上下文窗口 */
    private static final int MAX_HISTORY = 30;

    private final ModelProviderService providerService;
    private final ChatModelClientFactory clientFactory;
    private final ChatConversationMapper conversationMapper;
    private final ChatMessageMapper messageMapper;
    private final UsageLogMapper usageLogMapper;

    /** 同步对话 */
    @Transactional
    public ChatResp chat(Long userId, ChatReq req) {
        ModelProviderDO provider = providerService.resolve(req.getProviderCode());
        ChatConversationDO conv = getOrCreate(userId, req.getConversationId(), req.getContent(), provider.getCode());
        List<ChatMessage> history = loadMessages(conv.getId());
        history.add(ChatMessage.user(req.getContent()));

        long start = System.currentTimeMillis();
        try {
            ChatResult result = call(provider, history, req.getTemperature());
            messageMapper.insert(message(conv.getId(), ChatMessage.USER, req.getContent(), null));
            ChatMessage reply = ChatMessage.assistant(result.content());
            messageMapper.insert(message(conv.getId(), ChatMessage.ASSISTANT, reply.content(), result.completionTokens()));
            logUsage(provider, userId, result, System.currentTimeMillis() - start, true, null);
            return ChatResp.of(conv.getId(), conv.getTitle(), provider.getCode(), reply,
                    result.promptTokens(), result.completionTokens());
        } catch (BusinessException e) {
            logUsage(provider, userId, null, System.currentTimeMillis() - start, false, e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            logUsage(provider, userId, null, System.currentTimeMillis() - start, false, e.getMessage());
            throw e;
        }
    }

    /** 流式对话：每收到一段增量调用 onDelta，阻塞直到流结束并返回完整结果 */
    public ChatResp chatStream(Long userId, ChatReq req, Consumer<String> onDelta) {
        ModelProviderDO provider = providerService.resolve(req.getProviderCode());
        ChatConversationDO conv = getOrCreate(userId, req.getConversationId(), req.getContent(), provider.getCode());
        List<ChatMessage> history = loadMessages(conv.getId());
        history.add(ChatMessage.user(req.getContent()));
        messageMapper.insert(message(conv.getId(), ChatMessage.USER, req.getContent(), null));

        StringBuilder full = new StringBuilder();
        AtomicReference<Throwable> error = new AtomicReference<>();
        long start = System.currentTimeMillis();
        clientFactory.get(provider.getType()).chatStream(provider,
                new ChatRequest(withSystem(provider, history), temperature(provider, req.getTemperature()), provider.getMaxTokens()),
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
        long cost = System.currentTimeMillis() - start;
        if (error.get() != null) {
            BusinessException be = error.get() instanceof BusinessException b ? b
                    : new BusinessException(ErrorCode.MODEL_CALL_FAILED, error.get().getMessage());
            // 失败信息只记入调用日志，不写入会话上下文
            logUsage(provider, userId, null, cost, false, be.getMessage());
            throw be;
        }

        ChatMessage reply = ChatMessage.assistant(full.toString());
        messageMapper.insert(message(conv.getId(), ChatMessage.ASSISTANT, reply.content(), null));
        logUsage(provider, userId, null, cost, true, null);
        return ChatResp.of(conv.getId(), conv.getTitle(), provider.getCode(), reply, null, null);
    }

    public List<ChatConversationDO> conversations(Long userId) {
        return conversationMapper.selectList(Wrappers.<ChatConversationDO>lambdaQuery()
                .eq(ChatConversationDO::getUserId, userId)
                .orderByDesc(ChatConversationDO::getUpdateTime));
    }

    public ChatResp.History history(Long userId, Long conversationId) {
        ChatConversationDO conv = requireOwn(userId, conversationId);
        return new ChatResp.History(conv.getId(), conv.getTitle(), conv.getProviderCode(), loadMessages(conv.getId()));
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

    // ---------- 内部 ----------

    private ChatResult call(ModelProviderDO provider, List<ChatMessage> messages, Double temperature) {
        return clientFactory.get(provider.getType()).chat(provider,
                new ChatRequest(withSystem(provider, messages), temperature(provider, temperature), provider.getMaxTokens()));
    }

    /** 供应商配置了系统提示词则置于最前 */
    private static List<ChatMessage> withSystem(ModelProviderDO p, List<ChatMessage> history) {
        if (p.getSystemPrompt() == null || p.getSystemPrompt().isBlank()) {
            return history;
        }
        List<ChatMessage> out = new ArrayList<>(history.size() + 1);
        out.add(ChatMessage.system(p.getSystemPrompt()));
        out.addAll(history);
        return out;
    }

    private static Double temperature(ModelProviderDO p, Double override) {
        return override != null ? override : p.getTemperature();
    }

    private void logUsage(ModelProviderDO p, Long userId, ChatResult result, long costMs, boolean ok, String error) {
        UsageLogDO l = new UsageLogDO();
        l.setUserId(userId);
        l.setProviderCode(p.getCode());
        l.setModelName(p.getModelName());
        if (result != null) {
            l.setPromptTokens(result.promptTokens());
            l.setCompletionTokens(result.completionTokens());
        }
        l.setCostMs((int) Math.min(costMs, Integer.MAX_VALUE));
        l.setSuccess(ok ? 1 : 0);
        if (error != null) {
            l.setErrorMsg(error.length() > ERROR_LEN ? error.substring(0, ERROR_LEN) : error);
        }
        usageLogMapper.insert(l);
    }

    private ChatConversationDO getOrCreate(Long userId, Long conversationId, String content, String providerCode) {
        if (conversationId != null) {
            return requireOwn(userId, conversationId);
        }
        ChatConversationDO conv = new ChatConversationDO();
        conv.setUserId(userId);
        conv.setTitle(content.length() > TITLE_LEN ? content.substring(0, TITLE_LEN) + "…" : content);
        conv.setProviderCode(providerCode);
        conversationMapper.insert(conv);
        return conv;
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
