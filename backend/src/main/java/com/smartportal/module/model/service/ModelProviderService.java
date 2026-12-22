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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ModelProviderService {

    public static final String MASK = "******";
    private static final String SCENE_TEST = "TEST";

    private final ModelProviderMapper providerMapper;
    private final ChatModelClientFactory clientFactory;
    private final ApiCipher cipher;
    private final QuotaService quotaService;
    private final UsageLogger usageLogger;

    /** 列表（密钥脱敏，附带今日费用） */
    public List<ModelProviderDO> list() {
        List<ModelProviderDO> list = providerMapper.selectList(Wrappers.<ModelProviderDO>lambdaQuery()
                .orderByDesc(ModelProviderDO::getIsDefault)
                .orderByAsc(ModelProviderDO::getSort).orderByAsc(ModelProviderDO::getId));
        Map<String, BigDecimal> today = quotaService.todayCostByProvider();
        list.forEach(p -> {
            p.setApiKey(mask(cipher.decrypt(p.getApiKey())));
            p.setTodayCost(today.getOrDefault(p.getCode(), BigDecimal.ZERO));
            p.setBlocked(isBlocked(p, today.getOrDefault(p.getCode(), BigDecimal.ZERO)));
        });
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
        applyUsageSettings(db, req);

        boolean setDefault = req.getIsDefault() != null && req.getIsDefault() == 1;
        db.setIsDefault(setDefault ? 1 : (db.getIsDefault() == null ? 0 : db.getIsDefault()));
        if (db.getId() == null) {
            providerMapper.insert(db);
        } else {
            providerMapper.updateById(db);
            // updateById 会跳过空值，可被清空的字段需要显式写入
            providerMapper.update(null, Wrappers.<ModelProviderDO>lambdaUpdate()
                    .eq(ModelProviderDO::getId, db.getId())
                    .set(ModelProviderDO::getFallbackId, db.getFallbackId())
                    .set(ModelProviderDO::getDailyLimit, db.getDailyLimit())
                    .set(ModelProviderDO::getRemark, db.getRemark())
                    .set(ModelProviderDO::getSystemPrompt, db.getSystemPrompt()));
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

    /** 备用模型、单价、每日上限 */
    private void applyUsageSettings(ModelProviderDO db, ProviderSaveReq req) {
        if (req.getFallbackId() != null) {
            if (req.getFallbackId().equals(req.getId())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "备用模型不能选择自己");
            }
            if (providerMapper.selectById(req.getFallbackId()) == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "备用模型不存在");
            }
        }
        db.setFallbackId(req.getFallbackId());
        db.setInputPrice(price(req.getInputPrice(), "输入单价"));
        db.setOutputPrice(price(req.getOutputPrice(), "输出单价"));
        BigDecimal limit = price(req.getDailyLimit(), "每日费用上限");
        db.setDailyLimit(limit.signum() == 0 ? null : limit);
        db.setLimitAction(ModelProviderDO.ACTION_BLOCK.equals(req.getLimitAction())
                ? ModelProviderDO.ACTION_BLOCK                 : ModelProviderDO.ACTION_WARN);
        db.setVision(req.getVision() != null && req.getVision() == 1 ? 1 : 0);
    }

    private static BigDecimal price(BigDecimal v, String label) {
        if (v == null) {
            return BigDecimal.ZERO;
        }
        if (v.signum() < 0 || v.compareTo(BigDecimal.valueOf(1_000_000)) > 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, label + "必须在 0 到 1000000 之间");
        }
        return v;
    }

    @Transactional
    public void delete(Long id) {
        providerMapper.deleteById(id);
        // 其他供应商若把它设为备用模型，则解除
        providerMapper.update(null, Wrappers.<ModelProviderDO>lambdaUpdate()
                .eq(ModelProviderDO::getFallbackId, id)
                .set(ModelProviderDO::getFallbackId, null));
    }

    /** 按标识查找供应商（不论是否启用） */
    public ModelProviderDO findByCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return providerMapper.selectOne(Wrappers.<ModelProviderDO>lambdaQuery().eq(ModelProviderDO::getCode, code));
    }

    /** 按标识查找启用中的供应商 */
    public ModelProviderDO findByCodeEnabled(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return providerMapper.selectOne(Wrappers.<ModelProviderDO>lambdaQuery()
                .eq(ModelProviderDO::getCode, code).eq(ModelProviderDO::getEnabled, 1));
    }

    /** 解析要使用的供应商：指定 > 默认 > 第一个启用 */
    public ModelProviderDO resolve(String code) {
        ModelProviderDO p = findByCodeEnabled(code);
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

    /** 主模型的备用供应商：未配置、指向自己或已停用时返回 null */
    public ModelProviderDO fallbackOf(ModelProviderDO primary) {
        if (primary.getFallbackId() == null || primary.getFallbackId().equals(primary.getId())) {
            return null;
        }
        ModelProviderDO fb = providerMapper.selectById(primary.getFallbackId());
        if (fb == null || fb.getEnabled() == null || fb.getEnabled() != 1) {
            return null;
        }
        fb.setApiKey(cipher.decrypt(fb.getApiKey()));
        return fb;
    }

    /** 连通性测试 */
    public Map<String, Object> test(Long userId, Long id) {
        ModelProviderDO p = providerMapper.selectById(id);
        if (p == null) {
            throw new BusinessException(ErrorCode.PROVIDER_NOT_FOUND);
        }
        Map<String, Object> r = new LinkedHashMap<>();
        p.setApiKey(cipher.decrypt(p.getApiKey()));
        r.put("provider", p.getCode());
        r.put("model", p.getModelName());
        long start = System.currentTimeMillis();
        String prompt = "回复“OK”两个字";
        try {
            ChatResult res = clientFactory.get(p.getType())
                    .chat(p, new ChatRequest(List.of(ChatMessage.user(prompt)), 0.0, 20));
            r.put("ok", true);
            r.put("reply", res.content());
            usageLogger.log(userId, p, res.promptTokens(), res.completionTokens(), null, res.content(),
                    System.currentTimeMillis() - start, true, null, SCENE_TEST);
        } catch (BusinessException e) {
            r.put("ok", false);
            r.put("error", e.getMessage());
            usageLogger.log(userId, p, null, null, null, "", System.currentTimeMillis() - start, false,
                    e.getMessage(), SCENE_TEST);
        }
        r.put("costMs", System.currentTimeMillis() - start);
        return r;
    }

    /** 复制一份供应商配置并改用更短的超时时间（用于指令识别等要求快速返回的场景） */
    public static ModelProviderDO withTimeout(ModelProviderDO p, int seconds) {
        ModelProviderDO q = new ModelProviderDO();
        q.setId(p.getId());
        q.setCode(p.getCode());
        q.setName(p.getName());
        q.setType(p.getType());
        q.setBaseUrl(p.getBaseUrl());
        q.setApiKey(p.getApiKey());
        q.setModelName(p.getModelName());
        q.setInputPrice(p.getInputPrice());
        q.setOutputPrice(p.getOutputPrice());
        q.setTimeoutSeconds(seconds);
        return q;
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

    private static boolean isBlocked(ModelProviderDO p, BigDecimal todayCost) {
        return ModelProviderDO.ACTION_BLOCK.equals(p.getLimitAction())
                && p.getDailyLimit() != null && p.getDailyLimit().signum() > 0
                && todayCost.compareTo(p.getDailyLimit()) >= 0;
    }

    private static String mask(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        return key.length() <= 8 ? MASK : key.substring(0, 4) + MASK;
    }
}
