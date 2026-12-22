package com.smartportal.module.model.spi;

import com.smartportal.module.model.entity.ModelProviderDO;

import java.util.List;

/**
 * 模型供应商 SPI：底层可插拔。
 * <p>新增一种模型接入方式 = 新增一个实现该接口的 @Component，无需改动其他代码。
 */
public interface ChatModelClient {

    /** 对应 ModelProviderDO.type，如 OPENAI_COMPAT */
    String type();

    /** 同步对话 */
    ChatResult chat(ModelProviderDO provider, ChatRequest request);

    /** 拉取供应商可用的模型名列表；不支持时返回空列表 */
    default List<String> listModels(ModelProviderDO provider) {
        return List.of();
    }

    /** 流式对话（阻塞直到流结束，由调用方放到异步线程执行） */
    void chatStream(ModelProviderDO provider, ChatRequest request, StreamListener listener);
}
