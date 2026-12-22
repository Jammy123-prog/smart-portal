package com.smartportal.support;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 测试用的本地 OpenAI 兼容服务。
 * <ul>
 *   <li>模型名为 boom 时返回 HTTP 500</li>
 *   <li>模型名为 slow 时延迟 3 秒后正常返回</li>
 *   <li>其他情况：回复 "echo:" 加上用户的最后一条消息；请求带 system 消息时在前面加 "S|"</li>
 * </ul>
 */
public class MockModelServer implements AutoCloseable {

    private static final Pattern CONTENT = Pattern.compile("\"content\":\"([^\"]*)\"");
    private static final Pattern MODEL = Pattern.compile("\"model\":\"([^\"]*)\"");
    private static final Pattern TEXT = Pattern.compile("\"text\":\"([^\"]*)\"");
    /** 请求里的图片：OpenAI 兼容格式的 image_url，或 Ollama 格式的 images 数组 */
    private static final Pattern IMAGE = Pattern.compile("\"type\":\"image_url\"|\"images\":\\[\"[A-Za-z0-9+/]{20,}");

    private final HttpServer server;
    public final String baseUrl;
    /** 最近一次请求的报文，供测试断言“发给模型的内容” */
    public volatile String lastBody;
    /** 最近一次请求携带的图片数 */
    public volatile int lastImageCount;

    /** 模拟生成的周报：带代码块包裹，用于验证清理逻辑 */
    public static final String SAMPLE_REPORT = "```markdown\n# 工作周报（12月15日—12月21日）\n\n## 本周工作\n\n- **完成**登录模块开发\n- 梳理了需求文档\n\n| 事项 | 进度 |\n| --- | --- |\n| 登录模块 | 100% |\n\n## 下周计划\n\n1. 联调\n2. 提测\n```";

    /** 模拟生成的今日简报 */
    public static final String SAMPLE_BRIEFING = "## 今日重点\n\n- 继续推进手头的工作\n\n## 待办提醒\n\n- 先完成未完成事项\n\n## 一句话建议\n\n先做最重要的一件事。";

    public MockModelServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            String body;
            try (InputStream in = exchange.getRequestBody()) {
                body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            lastBody = body;
            Matcher m = MODEL.matcher(body);
            String model = m.find() ? m.group(1) : "";
            if ("boom".equals(model)) {
                send(exchange, 500, "application/json", "{\"error\":{\"message\":\"model exploded\"}}");
                return;
            }
            if ("slow".equals(model)) {
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            String user = "";
            int lastPos = -1;
            Matcher c = CONTENT.matcher(body);
            while (c.find()) {
                user = c.group(1);
                lastPos = c.start();
            }
            // 带图片的消息 content 为数组，文字在 text 字段里
            Matcher t = TEXT.matcher(body);
            while (t.find()) {
                if (t.start() > lastPos) {
                    user = t.group(1);
                    lastPos = t.start();
                }
            }
            Matcher img = IMAGE.matcher(body);
            lastImageCount = 0;
            while (img.find()) {
                lastImageCount++;
            }
            // 周报生成的请求（系统提示词含“职场写作助手”）返回一份示例周报；今日简报同理
            String reply = body.contains("职场写作助手") ? SAMPLE_REPORT
                    : body.contains("「今日简报」") ? SAMPLE_BRIEFING
                    : lastImageCount > 0 ? "看图(" + lastImageCount + ")：" + user
                    : (body.contains("\"role\":\"system\"") ? "S|" : "") + "echo:" + user;
            if (body.contains("\"stream\":true")) {
                String sse = "data: {\"choices\":[{\"delta\":{\"content\":\"" + reply + "\"}}]}\n\n"
                        + "data: [DONE]\n\n";
                send(exchange, 200, "text/event-stream", sse);
            } else {
                String safe = reply.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
                send(exchange, 200, "application/json", "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\""
                        + safe + "\"},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":5}}");
            }
        });
        // 多线程处理，避免“慢模型”占住唯一的处理线程，影响并发的其他请求
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    private static void send(com.sun.net.httpserver.HttpExchange exchange, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
