package com.smartportal.module.model.spi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.entity.ModelProviderDO;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** HTTP 类模型客户端公共逻辑：建连、发请求、错误转换、按行读取流 */
public abstract class HttpChatClient implements ChatModelClient {

    protected static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            // 固定用 HTTP/1.1，避免内网 http:// 模型服务因 HTTP/2 升级请求头而不响应
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /** 接口地址 */
    protected abstract String endpoint(ModelProviderDO provider);

    /** 请求体 */
    protected abstract String body(ModelProviderDO provider, ChatRequest request, boolean stream);

    /** 额外请求头（鉴权等） */
    protected abstract void header(HttpRequest.Builder builder, ModelProviderDO provider);

    /** 流式：把一行数据转成增量文本；返回 null 表示该行无内容 */
    protected abstract String deltaOf(String line);

    /** 非流式：从完整响应提取结果 */
    protected abstract ChatResult resultOf(JsonNode root);

    @Override
    public ChatResult chat(ModelProviderDO provider, ChatRequest request) {
        HttpResponse<String> resp = send(provider, request, false, HttpResponse.BodyHandlers.ofString());
        checkStatus(resp.statusCode(), resp.body());
        try {
            return resultOf(JSON.readTree(resp.body()));
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, "响应解析失败");
        }
    }

    @Override
    public void chatStream(ModelProviderDO provider, ChatRequest request, StreamListener listener) {
        try {
            HttpResponse<InputStream> resp = send(provider, request, true, HttpResponse.BodyHandlers.ofInputStream());
            StringBuilder full = new StringBuilder();
            try (InputStream body = resp.body();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8))) {
                if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    String err = new String(body.readAllBytes(), StandardCharsets.UTF_8);
                    throw new BusinessException(ErrorCode.MODEL_CALL_FAILED,
                            "供应商返回 HTTP " + resp.statusCode() + "：" + abbreviate(err));
                }
                String line;
                while ((line = reader.readLine()) != null) {
                    String delta = deltaOf(line);
                    if (delta != null && !delta.isEmpty()) {
                        full.append(delta);
                        listener.onDelta(delta);
                    }
                }
            }
            listener.onComplete(new ChatResult(full.toString(), null, null, "stop"));
        } catch (IOException e) {
            listener.onError(new BusinessException(ErrorCode.MODEL_CALL_FAILED, e.getMessage()));
        } catch (BusinessException e) {
            listener.onError(e);
        }
    }

    /** GET 一个 JSON 接口并解析（用于拉取模型列表等） */
    protected JsonNode getJson(ModelProviderDO provider, String url) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .GET();
        header(builder, provider);
        try {
            HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            checkStatus(resp.statusCode(), resp.body());
            return JSON.readTree(resp.body());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, connectMessage(e, provider.getBaseUrl()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, "请求被中断");
        }
    }

    private <T> HttpResponse<T> send(ModelProviderDO provider, ChatRequest request, boolean stream,
                                     HttpResponse.BodyHandler<T> handler) {
        long timeout = provider.getTimeoutSeconds() == null ? 120 : provider.getTimeoutSeconds();
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint(provider)))
                .timeout(Duration.ofSeconds(timeout))
                .header("Content-Type", "application/json")
                .header("Accept", stream ? "text/event-stream" : "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body(provider, request, stream), StandardCharsets.UTF_8));
        header(builder, provider);
        try {
            return http.send(builder.build(), handler);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, connectMessage(e, provider.getBaseUrl()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, "请求被中断");
        }
    }

    private void checkStatus(int status, String body) {
        if (status < 200 || status >= 300) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED,
                    "供应商返回 HTTP " + status + "：" + abbreviate(body));
        }
    }

    private static String connectMessage(IOException e, String baseUrl) {
        if (e instanceof java.net.ConnectException) {
            return "无法连接到 " + baseUrl + "，请检查接口地址与网络";
        }
        return "连接失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
    }

    protected static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }

    /** 解析 SSE 的 data 行；返回 null 表示非数据行或 [DONE] */
    protected static String sseData(String line) {
        if (line == null || !line.startsWith("data:")) {
            return null;
        }
        String data = line.substring(5).trim();
        return "[DONE]".equals(data) ? null : data;
    }

    /** 支持 a.b.0.c 形式取值（数字段表示数组下标） */
    protected static JsonNode at(JsonNode node, String path) {
        JsonNode cur = node;
        for (String key : path.split("\\.")) {
            if (cur == null) {
                return null;
            }
            cur = cur.isArray() && key.chars().allMatch(Character::isDigit) ? cur.get(Integer.parseInt(key)) : cur.get(key);
        }
        return cur;
    }

    protected static Integer intOrNull(JsonNode node) {
        return node == null || node.isNull() ? null : node.asInt();
    }

    protected static String textOrNull(JsonNode node) {
        return node == null || node.isNull() ? null : node.asText();
    }

    protected static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        if (array != null && array.isArray()) {
            array.forEach(n -> {
                String v = n.isTextual() ? n.asText() : textOrNull(n.get("id"));
                if (v != null && !v.isBlank()) {
                    out.add(v);
                }
            });
        }
        return out;
    }
}
