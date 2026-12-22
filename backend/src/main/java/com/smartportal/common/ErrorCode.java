package com.smartportal.common;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ErrorCode {

    SUCCESS(0, "成功"),
    BAD_REQUEST(400, "请求参数错误"),
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无权限访问"),
    NOT_FOUND(404, "资源不存在"),
    METHOD_NOT_ALLOWED(405, "请求方法不支持"),
    INTERNAL_ERROR(500, "系统内部异常"),

    LOGIN_FAILED(1001, "用户名或密码错误"),
    USER_DISABLED(1002, "账号已被禁用"),
    USER_EXISTS(1003, "用户名已存在"),
    LOGIN_TOO_MANY(1004, "登录失败次数过多，请 15 分钟后再试"),

    CATEGORY_EXISTS(2001, "分类名称已存在"),
    CATEGORY_IN_USE(2002, "分类下存在应用，无法删除"),
    APP_EXISTS(2101, "同一分类下应用名称已存在"),

    PROVIDER_CODE_EXISTS(3001, "模型供应商标识已存在"),
    PROVIDER_NOT_FOUND(3002, "模型供应商不存在或已禁用"),
    PROVIDER_TYPE_UNSUPPORTED(3003, "不支持的供应商类型"),
    MODEL_CALL_FAILED(3004, "模型调用失败"),
    QUOTA_EXCEEDED(3005, "今日费用已达上限"),
    AGENT_NOT_FOUND(3006, "智能体不存在或已停用"),
    AGENT_MODEL_UNAVAILABLE(3007, "智能体使用的模型不可用"),
    REPORT_NOT_FOUND(3008, "周报不存在"),
    REPORT_NO_LOGS(3009, "所选时间段内没有工作记录，请先记录工作内容"),
    REPORT_FILE_INVALID(4003, "请上传有效的 Word 文档（.docx）"),
    LAUNCH_NOT_CONFIGURED(3010, "该应用没有配置启动方案"),
    LAUNCH_BUSY(3011, "应用正在启动或停止，请稍候"),
    LAUNCH_INVALID(3012, "启动方案无效"),
    MODEL_NO_VISION(3013, "该模型未开启图片输入"),
    UPLOAD_TOO_LARGE(4001, "文件大小超出限制"),
    UPLOAD_TYPE_INVALID(4002, "仅支持 PNG/JPG/SVG/WebP 图片");

    private final int code;
    private final String message;
}
