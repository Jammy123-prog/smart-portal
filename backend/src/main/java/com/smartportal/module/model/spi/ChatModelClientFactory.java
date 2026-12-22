package com.smartportal.module.model.spi;

import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 按 provider.type 路由到对应实现；新增实现类由 Spring 自动收集 */
@Component
public class ChatModelClientFactory {

    private final Map<String, ChatModelClient> clients;

    public ChatModelClientFactory(List<ChatModelClient> list) {
        this.clients = list.stream().collect(Collectors.toUnmodifiableMap(ChatModelClient::type, Function.identity()));
    }

    public ChatModelClient get(String type) {
        ChatModelClient client = type == null ? null : clients.get(type);
        if (client == null) {
            throw new BusinessException(ErrorCode.PROVIDER_TYPE_UNSUPPORTED,
                    "不支持的供应商类型：" + type + "，可用：" + clients.keySet());
        }
        return client;
    }

    public Map<String, ChatModelClient> all() {
        return clients;
    }
}
