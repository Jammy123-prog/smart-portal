package com.smartportal.module.model.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.dto.ProviderSaveReq;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.mapper.ModelProviderMapper;
import com.smartportal.module.model.spi.ChatMessage;
import com.smartportal.module.model.spi.ChatModelClientFactory;
import com.smartportal.module.model.spi.ChatRequest;
import com.smartportal.module.model.spi.ChatResult;
import com.smartportal.security.ApiCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ModelProviderService {

    public static final String MASK = "******";

    private final ModelProviderMapper providerMapper;
    private final ChatModelClientFactory clientFactory;
    private final ApiCipher cipher;

    /** 列表（密钥脱敏） */
    public List<ModelProviderDO> list() {
        List<ModelProviderDO> list = providerMapper.selectList(Wrappers.<ModelProviderDO>lambdaQuery()
                .orderByDesc(ModelProviderDO::getIsDefault)
                .orderByAsc(ModelProviderDO::getSort).orderByAsc(ModelProviderDO::getId));
        list.forEach(p -> p.setApiKey(mask(cipher.decrypt(p.getApiKey()))));
        return list;
    }

    /** 启动时把历史明文密钥加密落库 */
    @EventListener(ApplicationReadyEvent.class)
    public void encryptLegacyKeys() {
        for (ModelProviderDO p : providerMapper.selectList(null)) {
            if (p.getApiKey() != null && !p.getApiKey().isEmpty() && !cipher.isEncrypted(p.getApiKey())) {
                providerMapper.update(null, Wrappers.<ModelProviderDO>lambdaUpdate()
                        .eq(ModelProviderDO::getId, p.getId())
                        .set(ModelProviderDO::getApiKey, cipher.encrypt(p.getApiKey())));
            }
        }
    }

    private static boolean keepOldKey(String apiKey) {
        // 为空或带脱敏占位符（如 sk-1******）表示不修改密钥
        return apiKey == null || apiKey.isBlank() || apiKey.endsWith(MASK);
    }

    @Transactional
    public ModelProviderDO save(ProviderSaveReq req) {
        ModelProviderDO db = req.getId() == null ? null : providerMapper.selectById(req.getId());
        if (db == null) {
            db = new ModelProviderDO();
            db.setEnabled(1);
        }
        Long dup = providerMapper.selectCount(Wrappers.<ModelProviderDO>lambdaQuery()
                .eq(ModelProviderDO::getCode, req.getCode())
                .ne(req.getId() != null, ModelProviderDO::getId, req.getId()));
        if (dup != null && dup > 0) {
            throw new BusinessException(ErrorCode.PROVIDER_CODE_EXISTS);
        }
        clientFactory.get(req.getType()); // 校验协议类型受支持

        db.setCode(req.getCode());
        db.setName(req.getName());
        db.setType(req.getType());
        db.setBaseUrl(req.getBaseUrl());
        if (!keepOldKey(req.getApiKey())) {
            db.setApiKey(cipher.encrypt(req.getApiKey()));
        }
        if (db.getApiKey() == null) {
            db.setApiKey("");
        }
        db.setModelName(req.getModelName());
        db.setSystemPrompt(req.getSystemPrompt());
        db.setTemperature(req.getTemperature() == null ? 0.7 : req.getTemperature());
        db.setMaxTokens(req.getMaxTokens() == null ? 2048 : req.getMaxTokens());
        db.setTimeoutSeconds(req.getTimeoutSeconds() == null ? 120 : req.getTimeoutSeconds());
        db.setSort(req.getSort() == null ? 0 : req.getSort());
        if (req.getEnabled() != null) {
            db.setEnabled(req.getEnabled());
        }
        db.setRemark(req.getRemark());

        boolean setDefault = req.getIsDefault() != null && req.getIsDefault() == 1;
        db.setIsDefault(setDefault ? 1 : (db.getIsDefault() == null ? 0 : db.getIsDefault()));
        if (db.getId() == null) {
            providerMapper.insert(db);
        } else {
            providerMapper.updateById(db);
        }
        if (setDefault) {
            providerMapper.update(null, Wrappers.<ModelProviderDO>lambdaUpdate()
                    .eq(ModelProviderDO::getIsDefault, 1)
                    .ne(ModelProviderDO::getId, db.getId())
                    .set(ModelProviderDO::getIsDefault, 0));
        }
        db.setApiKey(mask(cipher.decrypt(db.getApiKey())));
        return db;
    }

    @Transactional
    public void delete(Long id) {
        providerMapper.deleteById(id);
    }

    /** 解析要使用的供应商：指定 > 默认 > 第一个启用 */
    public ModelProviderDO resolve(String code) {
        ModelProviderDO p = null;
        if (code != null && !code.isBlank()) {
            p = providerMapper.selectOne(Wrappers.<ModelProviderDO>lambdaQuery()
                    .eq(ModelProviderDO::getCode, code).eq(ModelProviderDO::getEnabled, 1));
        }
        if (p == null) {
            p = providerMapper.selectOne(Wrappers.<ModelProviderDO>lambdaQuery()
                    .eq(ModelProviderDO::getEnabled, 1).eq(ModelProviderDO::getIsDefault, 1)
                    .orderByAsc(ModelProviderDO::getSort).last("limit 1"));
        }
        if (p == null) {
            p = providerMapper.selectOne(Wrappers.<ModelProviderDO>lambdaQuery()
                    .eq(ModelProviderDO::getEnabled, 1)
                    .orderByAsc(ModelProviderDO::getSort).orderByAsc(ModelProviderDO::getId).last("limit 1"));
        }
        if (p == null) {
            throw new BusinessException(ErrorCode.PROVIDER_NOT_FOUND, "未配置可用的模型供应商");
        }
        p.setApiKey(cipher.decrypt(p.getApiKey()));
        return p;
    }

    /** 连通性测试 */
    public Map<String, Object> test(Long id) {
        ModelProviderDO p = providerMapper.selectById(id);
        if (p == null) {
            throw new BusinessException(ErrorCode.PROVIDER_NOT_FOUND);
        }
        Map<String, Object> r = new LinkedHashMap<>();
        p.setApiKey(cipher.decrypt(p.getApiKey()));
        r.put("provider", p.getCode());
        r.put("model", p.getModelName());
        long start = System.currentTimeMillis();
        try {
            ChatResult res = clientFactory.get(p.getType())
                    .chat(p, new ChatRequest(List.of(ChatMessage.user("回复“OK”两个字")), 0.0, 20));
            r.put("ok", true);
            r.put("reply", res.content());
        } catch (BusinessException e) {
            r.put("ok", false);
            r.put("error", e.getMessage());
        }
        r.put("costMs", System.currentTimeMillis() - start);
        return r;
    }

    /** 拉取供应商的可用模型列表（用于选择 modelName） */
    public List<String> listModels(String type, String baseUrl, String apiKey) {
        ModelProviderDO p = new ModelProviderDO();
        p.setType(type);
        p.setBaseUrl(baseUrl);
        // 掩码占位表示沿用已保存的密钥：这里无法得知具体供应商，按未提供处理
        p.setApiKey(keepOldKey(apiKey) ? null : apiKey);
        return clientFactory.get(type).listModels(p);
    }

    public List<Map<String, String>> types() {
        List<Map<String, String>> list = new ArrayList<>();
        clientFactory.all().forEach((type, bean) -> {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("type", type);
            m.put("impl", bean.getClass().getSimpleName());
            list.add(m);
        });
        return list;
    }

    private static String mask(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        return key.length() <= 8 ? MASK : key.substring(0, 4) + MASK;
    }
}
