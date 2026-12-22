package com.smartportal.security;

import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/** 校验 @RequireAdmin；需注册在 AuthInterceptor 之后 */
@Component
public class AdminInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(@NonNull HttpServletRequest req, @NonNull HttpServletResponse res,
                             @NonNull Object handler) {
        if (handler instanceof HandlerMethod hm) {
            RequireAdmin onMethod = hm.getMethodAnnotation(RequireAdmin.class);
            RequireAdmin onClass = hm.getBeanType().getAnnotation(RequireAdmin.class);
            if ((onMethod != null || onClass != null) && !UserContextHolder.isAdmin()) {
                throw new BusinessException(ErrorCode.FORBIDDEN);
            }
        }
        return true;
    }
}
