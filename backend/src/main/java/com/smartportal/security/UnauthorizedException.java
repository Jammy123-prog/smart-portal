package com.smartportal.security;

import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;

/** 未登录/Token 失效，交由全局异常处理器输出 HTTP 401 */
public class UnauthorizedException extends BusinessException {

    public static final UnauthorizedException INSTANCE = new UnauthorizedException();

    private UnauthorizedException() {
        super(ErrorCode.UNAUTHORIZED);
    }
}
