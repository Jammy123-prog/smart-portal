package com.smartportal.module.model.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.module.model.entity.UsageLogDO;
import com.smartportal.module.model.mapper.UsageLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 模型调用统计（近 N 天的调用次数、token、费用、成功率，按天与按供应商聚合） */
@Service
@RequiredArgsConstructor
public class UsageStatService {

    private final UsageLogMapper usageLogMapper;

    public record Day(String date, long calls, long success, long tokens, BigDecimal cost) {
    }

    public record Provider(String code, long calls, long success, long tokens, long avgCostMs, BigDecimal cost) {
    }

    public record Overview(long calls, long success, double successRate, long tokens, long avgCostMs, BigDecimal cost) {
    }

    public record Stats(Overview overview, List<Day> byDay, List<Provider> byProvider, long totalCalls) {
    }

    public Stats stats(int days) {
        int n = Math.min(Math.max(days, 1), 90);
        LocalDateTime since = LocalDate.now().minusDays(n - 1).atStartOfDay();
        List<UsageLogDO> logs = usageLogMapper.selectList(Wrappers.<UsageLogDO>lambdaQuery()
                .ge(UsageLogDO::getCreateTime, since));

        // 补齐无数据的日期；数组依次为 调用数、成功数、token、耗时、费用
        Map<String, BigDecimal> costByDay = new TreeMap<>();
        Map<String, long[]> byDay = new TreeMap<>();
        for (int i = 0; i < n; i++) {
            byDay.put(since.toLocalDate().plusDays(i).toString(), new long[4]);
        }
        Map<String, long[]> byProvider = new LinkedHashMap<>();
        Map<String, BigDecimal> costByProvider = new LinkedHashMap<>();
        long calls = 0, ok = 0, tokens = 0, cost = 0;
        BigDecimal totalCost = BigDecimal.ZERO;

        for (UsageLogDO l : logs) {
            long t = nvl(l.getPromptTokens()) + nvl(l.getCompletionTokens());
            boolean success = l.getSuccess() != null && l.getSuccess() == 1;
            long c = nvl(l.getCostMs());
            BigDecimal money = l.getCost() == null ? BigDecimal.ZERO : l.getCost();
            String code = l.getProviderCode() == null ? "-" : l.getProviderCode();

            if (l.getCreateTime() != null) {
                String day = l.getCreateTime().toLocalDate().toString();
                long[] d = byDay.get(day);
                if (d != null) {
                    d[0]++;
                    d[1] += success ? 1 : 0;
                    d[2] += t;
                }
                costByDay.merge(day, money, BigDecimal::add);
            }
            long[] p = byProvider.computeIfAbsent(code, k -> new long[4]);
            p[0]++;
            p[1] += success ? 1 : 0;
            p[2] += t;
            p[3] += c;
            costByProvider.merge(code, money, BigDecimal::add);
            calls++;
            ok += success ? 1 : 0;
            tokens += t;
            cost += c;
            totalCost = totalCost.add(money);
        }

        List<Day> daysOut = new ArrayList<>();
        byDay.forEach((d, v) -> daysOut.add(new Day(d.substring(5), v[0], v[1], v[2],
                costByDay.getOrDefault(d, BigDecimal.ZERO))));
        List<Provider> provOut = new ArrayList<>();
        byProvider.forEach((code, v) -> provOut.add(new Provider(code, v[0], v[1], v[2],
                v[0] == 0 ? 0 : v[3] / v[0], costByProvider.getOrDefault(code, BigDecimal.ZERO))));

        Long all = usageLogMapper.selectCount(null);
        long total = all == null ? 0L : all;
        return new Stats(
                new Overview(calls, ok, calls == 0 ? 0 : Math.round(ok * 1000.0 / calls) / 10.0, tokens,
                        calls == 0 ? 0 : cost / calls, totalCost),
                daysOut, provOut, total);
    }

    private static long nvl(Integer i) {
        return i == null ? 0 : i;
    }
}
