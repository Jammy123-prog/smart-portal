package com.smartportal.module.model.spi;

/** 流式回调 */
public interface StreamListener {

    /** 收到一段增量文本 */
    void onDelta(String delta);

    /** 流正常结束 */
    void onComplete(ChatResult result);

    /** 发生异常 */
    void onError(Throwable t);
}
