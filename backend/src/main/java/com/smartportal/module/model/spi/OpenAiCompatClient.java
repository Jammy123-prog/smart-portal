package com.smartportal.module.model.spi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.entity.ModelProviderDO;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.net.http.HttpRequest;

/**
 * OpenAI 兼容协议客户端，适用于：OpenAI、DeepSeek、通义千问(DashScope)、智谱 GLM、Kimi、Ollama(/v1) 等。
 * 请求 POST {baseUrl}/chat/completions
 */
@Component
public class OpenAiCompatClient extends HttpChatClient {

    public static final String TYPE = "OPENAI_COMPAT";

    @Override
    public String type() {
        return TYPE;
    }

    /** GET {baseUrl}/models → {"data":[{"id":"..."}]} */
    @Override
    public List<String> listModels(ModelProviderDO p) {
        JsonNode root = getJson(p, trimSlash(p.getBaseUrl()) + "/models");
        return texts(root.get("data"));
    }

    @Override
    protected String endpoint(ModelProviderDO p) {
        return trimSlash(p.getBaseUrl()) + "/chat/completions";
    }

    @Override
    protected String body(ModelProviderDO p, ChatRequest req, boolean stream) {
        ObjectNode root = JSON.createObjectNode();
        root.put("model", p.getModelName());
        root.put("stream", stream);
        if (req.temperature() != null) {
            root.put("temperature", req.temperature());
        }
        if (req.maxTokens() != null) {
            root.put("max_tokens", req.maxTokens());
        }
        ArrayNode messages = root.putArray("messages");
        req.messages().forEach(m -> {
            ObjectNode msg = messages.addObject().put("role", m.role());
            if (m.hasImages()) {
                // 多模态格式：content 为数组，依次放文字和图片
                ArrayNode parts = msg.putArray("content");
                parts.addObject().put("type", "text").put("text", m.content() == null ? "" : m.content());
                for (String img : m.images()) {
                    parts.addObject().put("type", "image_url").putObject("image_url").put("url", img);
                }
            } else {
                msg.put("content", m.content());
            }
        });
        return root.toString();
    }

    @Override
    protected void header(HttpRequest.Builder builder, ModelProviderDO p) {
        if (p.getApiKey() != null && !p.getApiKey().isBlank()) {
            builder.header("Authorization", "Bearer " + p.getApiKey());
        }
    }

    @Override
    protected String deltaOf(String line) {
        String data = sseData(line);
        if (data == null) {
            return null;
        }
        try {
            JsonNode delta = at(JSON.readTree(data), "choices.0.delta.content");
            return textOrNull(delta);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, "流式响应解析失败");
        }
    }

    @Override
    protected ChatResult resultOf(JsonNode root) {
        JsonNode err = root.get("error");
        if (err != null && !err.isNull()) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, abbreviate(err.toString()));
        }
        String content = textOrNull(at(root, "choices.0.message.content"));
        return new ChatResult(content,
                intOrNull(at(root, "usage.prompt_tokens")),
                intOrNull(at(root, "usage.completion_tokens")),
                textOrNull(at(root, "choices.0.finish_reason")));
    }

    private static String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
