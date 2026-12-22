package com.smartportal.module.model.spi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.entity.ModelProviderDO;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Ollama 原生协议客户端，适用于本地部署的 Ollama（如 http://localhost:11434）。
 * 流式响应为 NDJSON（每行一个 JSON），与 OpenAI 的 SSE 不同，用来演示协议层的可插拔。
 */
@Component
public class OllamaClient extends HttpChatClient {

    public static final String TYPE = "OLLAMA";

    @Override
    public String type() {
        return TYPE;
    }

    /** GET {baseUrl}/api/tags → {"models":[{"name":"..."}]} */
    @Override
    public List<String> listModels(ModelProviderDO p) {
        JsonNode root = getJson(p, trimSlash(p.getBaseUrl()) + "/api/tags");
        List<String> out = new ArrayList<>();
        if (root.path("models").isArray()) {
            root.get("models").forEach(n -> out.add(n.path("name").asText()));
        }
        return out;
    }

    @Override
    protected String endpoint(ModelProviderDO p) {
        return trimSlash(p.getBaseUrl()) + "/api/chat";
    }

    @Override
    protected String body(ModelProviderDO p, ChatRequest req, boolean stream) {
        ObjectNode root = JSON.createObjectNode();
        root.put("model", p.getModelName());
        root.put("stream", stream);
        ObjectNode options = root.putObject("options");
        if (req.temperature() != null) {
            options.put("temperature", req.temperature());
        }
        if (req.maxTokens() != null) {
            options.put("num_predict", req.maxTokens());
        }
        ArrayNode messages = root.putArray("messages");
        req.messages().forEach(m -> {
            ObjectNode msg = messages.addObject().put("role", m.role());
            if (m.hasImages()) {
                msg.put("content", m.content() == null ? "" : m.content());
                ArrayNode images = msg.putArray("images");
                // Ollama 只接收不带 data URL 前缀的 base64
                for (String img : m.images()) {
                    images.add(img.substring(img.indexOf(',') + 1));
                }
            } else {
                msg.put("content", m.content());
            }
        });
        return root.toString();
    }

    @Override
    protected void header(java.net.http.HttpRequest.Builder builder, ModelProviderDO p) {
        // Ollama 本地服务无需鉴权
    }

    @Override
    protected String deltaOf(String line) {
        if (line == null || line.isBlank()) {
            return null;
        }
        JsonNode node = parse(line);
        if (node.path("error").isTextual()) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, node.get("error").asText());
        }
        return textOrNull(at(node, "message.content"));
    }

    @Override
    protected ChatResult resultOf(JsonNode root) {
        if (root.path("error").isTextual()) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, root.get("error").asText());
        }
        Integer tokens = intOrNull(root.get("eval_count"));
        return new ChatResult(textOrNull(at(root, "message.content")), intOrNull(root.get("prompt_eval_count")), tokens,
                root.path("done").asBoolean() ? "stop" : null);
    }

    private static JsonNode parse(String line) {
        try {
            return JSON.readTree(line);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, "流式响应解析失败");
        }
    }

    private static String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
