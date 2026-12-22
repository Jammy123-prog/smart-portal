package com.smartportal.module.model.spi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartportal.common.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 校验两种协议的响应解析（不依赖网络） */
class ChatModelClientParseTest {

    private final OpenAiCompatClient openAi = new OpenAiCompatClient();
    private final OllamaClient ollama = new OllamaClient();

    @Test
    void openAiStreamDelta() {
        assertEquals("你好", openAi.deltaOf("data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}"));
        assertNull(openAi.deltaOf("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}"));
        assertNull(openAi.deltaOf("data: [DONE]"));
        assertNull(openAi.deltaOf(""));
    }

    @Test
    void openAiFullResult() throws Exception {
        String json = "{\"choices\":[{\"message\":{\"content\":\"OK\"},\"finish_reason\":\"stop\"}],"
                + "\"usage\":{\"prompt_tokens\":5,\"completion_tokens\":1}}";
        ChatResult r = openAi.resultOf(new ObjectMapper().readTree(json));
        assertEquals("OK", r.content());
        assertEquals(5, r.promptTokens());
        assertEquals(1, r.completionTokens());
    }

    @Test
    void openAiErrorBecomesBusinessException() throws Exception {
        String json = "{\"error\":{\"message\":\"Invalid API key\",\"type\":\"authentication_error\"}}";
        BusinessException e = assertThrows(BusinessException.class,
                () -> openAi.resultOf(new ObjectMapper().readTree(json)));
        assertTrue(e.getMessage().contains("Invalid API key"));
    }

    @Test
    void ollamaNdjson() {
        assertEquals("你好", ollama.deltaOf("{\"model\":\"x\",\"message\":{\"role\":\"assistant\",\"content\":\"你好\"},\"done\":false}"));
        assertNull(ollama.deltaOf("{\"done\":true,\"eval_count\":3}"));
        assertNull(ollama.deltaOf(""));
    }

    @Test
    void ollamaStreamError() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> ollama.deltaOf("{\"error\":\"model not found\"}"));
        assertTrue(e.getMessage().contains("model not found"));
    }
}
