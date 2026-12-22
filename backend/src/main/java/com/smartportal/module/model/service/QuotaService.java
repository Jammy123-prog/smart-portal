package com.smartportal.module.model.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.entity.UsageLogDO;
import com.smartportal.module.model.mapper.ModelProviderMapper;
import com.smartportal.module.model.mapper.UsageLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 模型费用与配额：按当日调用日志统计费用，超过供应商设置的每日上限时提醒或停止调用 */
@Service
@RequiredArgsConstructor
public class QuotaService {

    /** 用量达到上限的这一比例即视为需要提醒 */
    private static final int ALERT_PERCENT = 80;

    public record Alert(String code, String name, BigDecimal todayCost, BigDecimal dailyLimit,
                        int percent, boolean blocked) {
    }

    private final UsageLogMapper usageLogMapper;
    private final ModelProviderMapper providerMapper;

    /** 当日各供应商已产生的费用 */
    public Map<String, BigDecimal> todayCostByProvider() {
        Map<String, BigDecimal> out = new HashMap<>();
        for (UsageLogDO l : todayLogs()) {
            if (l.getCost() != null && l.getProviderCode() != null) {
                out.merge(l.getProviderCode(), l.getCost(), BigDecimal::add);
            }
        }
        return out;
    }

    /** 调用前检查：供应商设置为“超过上限停止调用”且当日费用已达上限时拒绝调用 */
    public void assertAllowed(ModelProviderDO p) {
        if (p == null || !isBlocking(p)) {
            return;
        }
        BigDecimal used = todayCostByProvider().getOrDefault(p.getCode(), BigDecimal.ZERO);
        if (used.compareTo(p.getDailyLimit()) >= 0) {
            throw new BusinessException(ErrorCode.QUOTA_EXCEEDED,
                    "「" + p.getName() + "」今日费用已达上限 ¥" + p.getDailyLimit().stripTrailingZeros().toPlainString() + "，已停止调用");
        }
    }

    /** 用量达到上限 80% 及以上的供应商 */
    public List<Alert> alerts() {
        Map<String, BigDecimal> used = todayCostByProvider();
        List<Alert> out = new ArrayList<>();
        for (ModelProviderDO p : providerMapper.selectList(Wrappers.<ModelProviderDO>lambdaQuery()
                .isNotNull(ModelProviderDO::getDailyLimit).eq(ModelProviderDO::getEnabled, 1))) {
            BigDecimal cost = used.getOrDefault(p.getCode(), BigDecimal.ZERO);
            int percent = percent(cost, p);
            if (percent >= ALERT_PERCENT) {
                out.add(new Alert(p.getCode(), p.getName(), cost, p.getDailyLimit(), percent, isBlocking(p)));
            }
        }
        return out;
    }

    public int percent(BigDecimal cost, ModelProviderDO p) {
        if (cost == null || p.getDailyLimit() == null || p.getDailyLimit().signum() <= 0) {
            return 0;
        }
        return cost.multiply(BigDecimal.valueOf(100)).divide(p.getDailyLimit(), 0, RoundingMode.DOWN).intValue();
    }

    private static boolean isBlocking(ModelProviderDO p) {
        return ModelProviderDO.ACTION_BLOCK.equals(p.getLimitAction())
                && p.getDailyLimit() != null && p.getDailyLimit().signum() > 0;
    }

    private List<UsageLogDO> todayLogs() {
        return usageLogMapper.selectList(Wrappers.<UsageLogDO>lambdaQuery()
                .select(UsageLogDO::getProviderCode, UsageLogDO::getCost)
                .isNotNull(UsageLogDO::getCost)
                .ge(UsageLogDO::getCreateTime, LocalDate.now().atStartOfDay()));
    }
}
