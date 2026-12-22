package com.smartportal.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private static final String BEARER = "Bearer ";

    /** 无需登录即可访问的路径前缀 */
    private static final Set<String> PUBLIC_PREFIXES = Set.of(
            "/api/auth/login", "/api/auth/site",
            "/v3/api-docs", "/swagger-ui", "/doc.html", "/webjars",
            "/uploads/", "/actuator/health"
    );

    private final JwtTokenProvider tokenProvider;
    private final UserMapper userMapper;

    @Override
    public boolean preHandle(@NonNull HttpServletRequest req, @NonNull HttpServletResponse res,
                             @NonNull Object handler) {
        String path = req.getRequestURI();
        if (PUBLIC_PREFIXES.stream().anyMatch(path::startsWith)) {
            return true;
        }
        String header = req.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            throw UnauthorizedException.INSTANCE;
        }
        JwtTokenProvider.Payload payload = tokenProvider.parse(header.substring(BEARER.length()));
        // 每次请求回查数据库：账号被禁用或角色变更后立即生效
        UserDO user = payload == null ? null : userMapper.selectById(payload.userId());
        if (user == null || user.getStatus() == null || user.getStatus() == 0) {
            throw UnauthorizedException.INSTANCE;
        }
        UserContextHolder.set(new LoginUser(user.getId(), user.getUsername(), user.getRole()));
        return true;
    }

    @Override
    public void afterCompletion(@NonNull HttpServletRequest req, @NonNull HttpServletResponse res,
                               @NonNull Object handler, Exception ex) {
        UserContextHolder.clear();
    }
}
