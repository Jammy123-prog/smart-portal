package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.mapper.AppMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 应用可用性监测：HEAD 探测（对方不支持 HEAD 时退回 GET），结果保存在内存中。
 * 手动检测仅管理员可触发，避免被用作任意地址探测入口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppHealthService {

    public static final String UP = "UP";
    public static final String DOWN = "DOWN";
    public static final String UNKNOWN = "UNKNOWN";

    private static final int TIMEOUT_SECONDS = 8;
    /** 这些状态码说明站点在线，只是拒绝了自动探测 */
    private static final Set<Integer> RESTRICTED = Set.of(401, 403, 429);
    /** 部分站点对非浏览器 UA 直接返回 404/429，使用常见浏览器 UA 以减少误判 */
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36";

    public record Status(Long appId, String state, Integer code, Integer costMs, String message, LocalDateTime time) {
        public boolean isUp() {
            return UP.equals(state);
        }
    }

    private final AppMapper appMapper;
    private final Map<Long, Status> cache = new ConcurrentHashMap<>();
    private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
    private final HttpClient http = HttpClient.newBuilder()
            // 固定用 HTTP/1.1：默认会向 http:// 地址附带「升级到 HTTP/2」的请求头，
            // 部分内网服务（如 Vite 开发服务器）遇到该请求头后一直不响应，会被误判为无法访问
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** 最近一次探测结果（从未探测的应用不在返回中） */
    public Map<Long, Status> latest() {
        return new LinkedHashMap<>(cache);
    }

    /** 并发探测一批应用并等待全部完成后返回；ids 为空时检测全部启用应用 */
    public Map<Long, Status> check(List<Long> ids) {
        List<AppDO> apps = ids == null || ids.isEmpty()
                ? appMapper.selectList(Wrappers.<AppDO>lambdaQuery().eq(AppDO::getStatus, 1))
                : appMapper.selectBatchIds(ids);
        List<Future<?>> futures = new ArrayList<>();
        for (AppDO app : apps) {
            futures.add(pool.submit(() -> cache.put(app.getId(), probe(app))));
        }
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (Exception e) {
                log.warn("应用探测任务异常", e);
            }
        }
        return latest();
    }

    /** 每 30 分钟自动巡检一次启用中的应用 */
    @Scheduled(cron = "0 */30 * * * *")
    public void scheduledCheck() {
        try {
            check(List.of());
        } catch (Exception e) {
            log.warn("定时巡检失败", e);
        }
    }

    public Status probe(AppDO app) {
        long start = System.currentTimeMillis();
        Status s;
        try {
            URI uri = URI.create(app.getUrl() == null ? "" : app.getUrl().trim());
            String scheme = uri.getScheme();
            if (uri.getHost() == null || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                s = status(app.getId(), UNKNOWN, null, start,
                        "INTERNAL".equals(app.getOpenMode()) ? "门户内部页面，无需探测" : "地址无效或非 http(s) 链接");
            } else {
                int code = send(request(uri, false));
                // 部分站点对 HEAD 返回 404/405 等，退回 GET 以真实结果为准
                if (code >= 400) {
                    code = send(request(uri, true));
                }
                s = code < 400
                        ? status(app.getId(), UP, code, start, null)
                        // 站点在线但拦截了自动探测（需要登录 / 风控），仍视为可访问
                        : RESTRICTED.contains(code)
                        ? status(app.getId(), UP, code, start, "HTTP " + code + "（站点在线，但拦截了自动探测）")
                        : status(app.getId(), DOWN, code, start, "HTTP " + code);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            s = status(app.getId(), UNKNOWN, null, start, "探测被中断");
        } catch (Exception e) {
            s = status(app.getId(), DOWN, null, start, shorten(e));
        }
        cache.put(app.getId(), s);
        return s;
    }

    private int send(HttpRequest req) throws Exception {
        return http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static HttpRequest request(URI uri, boolean get) {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(TIMEOUT_SECONDS))
                .header("User-Agent", USER_AGENT);
        return get ? b.GET().build() : b.method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
    }

    private static Status status(Long id, String state, Integer code, long start, String message) {
        return new Status(id, state, code, (int) (System.currentTimeMillis() - start), message, LocalDateTime.now());
    }

    private static String shorten(Exception e) {
        String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return m.length() > 120 ? m.substring(0, 120) : m;
    }
}
