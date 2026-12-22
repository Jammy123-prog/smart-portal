package com.smartportal.security;

import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 登录失败限流：同一用户名在窗口期内失败超过阈值则暂时拒绝登录（单机内存实现） */
@Component
public class LoginAttemptService {

    private static final int MAX_FAILURES = 5;
    private static final long WINDOW_MS = 15 * 60 * 1000L;

    private final Map<String, Deque<Long>> failures = new ConcurrentHashMap<>();

    public void check(String username) {
        Deque<Long> q = failures.get(key(username));
        if (q == null) {
            return;
        }
        synchronized (q) {
            prune(q);
            if (q.size() >= MAX_FAILURES) {
                throw new BusinessException(ErrorCode.LOGIN_TOO_MANY);
            }
        }
    }

    public void recordFailure(String username) {
        Deque<Long> q = failures.computeIfAbsent(key(username), k -> new ArrayDeque<>());
        synchronized (q) {
            prune(q);
            q.addLast(System.currentTimeMillis());
        }
    }

    public void reset(String username) {
        failures.remove(key(username));
    }

    private static void prune(Deque<Long> q) {
        long boundary = System.currentTimeMillis() - WINDOW_MS;
        while (!q.isEmpty() && q.peekFirst() < boundary) {
            q.removeFirst();
        }
    }

    private static String key(String username) {
        return username == null ? "" : username.trim().toLowerCase();
    }
}
