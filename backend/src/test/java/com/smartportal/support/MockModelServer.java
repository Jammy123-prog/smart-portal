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

    private final HttpServer server;
    public final String baseUrl;

    public MockModelServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            String body;
            try (InputStream in = exchange.getRequestBody()) {
                body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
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
            Matcher c = CONTENT.matcher(body);
            while (c.find()) {
                user = c.group(1);
            }
            String reply = (body.contains("\"role\":\"system\"") ? "S|" : "") + "echo:" + user;
            if (body.contains("\"stream\":true")) {
                String sse = "data: {\"choices\":[{\"delta\":{\"content\":\"" + reply + "\"}}]}\n\n"
                        + "data: [DONE]\n\n";
                send(exchange, 200, "text/event-stream", sse);
            } else {
                send(exchange, 200, "application/json", "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\""
                        + reply + "\"},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":5}}");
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
