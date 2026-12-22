package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smartportal.module.model.entity.UsageLogDO;
import com.smartportal.module.model.mapper.UsageLogMapper;
import com.smartportal.module.portal.entity.AppAccessDO;
import com.smartportal.module.portal.mapper.AppAccessMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 个人活跃度：每天打开应用的次数与模型对话的次数 */
@Service
@RequiredArgsConstructor
public class ActivityService {

    /** 按日期统计的活跃次数 */
    public record Day(String date, long opens, long chats) {
        public long total() {
            return opens + chats;
        }
    }

    /** weeks 为周数；days 从 weeks 周前的周一开始，到今天为止；streak 为截至今天或昨天的连续活跃天数 */
    public record Activity(LocalDate startDate, int weeks, long total, long activeDays, int streak, List<Day> days) {
    }

    private static final int MAX_WEEKS = 26;
    private static final String DAY_EXPR = "CAST(create_time AS DATE)";

    private final AppAccessMapper accessMapper;
    private final UsageLogMapper usageLogMapper;

    public Activity activity(Long userId, int weeks) {
        int n = Math.min(Math.max(weeks, 1), MAX_WEEKS);
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(today.getDayOfWeek().getValue() - 1L).minusWeeks(n - 1);
        int length = n * 7;

        Map<String, long[]> byDate = new HashMap<>();
        count(byDate, 0, accessMapper.selectMaps(new QueryWrapper<AppAccessDO>()
                .select(DAY_EXPR + " AS d", "COUNT(*) AS c")
                .eq("user_id", userId)
                .ge("create_time", start.atStartOfDay())
                .groupBy(DAY_EXPR)));
        count(byDate, 1, usageLogMapper.selectMaps(new QueryWrapper<UsageLogDO>()
                .select(DAY_EXPR + " AS d", "COUNT(*) AS c")
                .eq("user_id", userId)
                .ge("create_time", start.atStartOfDay())
                .groupBy(DAY_EXPR)));

        // 只返回到今天为止的日期；最后一周不满 7 天时由前端补齐
        List<Day> days = new java.util.ArrayList<>(length);
        for (int i = 0; i < length; i++) {
            LocalDate d = start.plusDays(i);
            if (d.isAfter(today)) {
                break;
            }
            long[] v = byDate.getOrDefault(d.toString(), new long[2]);
            days.add(new Day(d.toString(), v[0], v[1]));
        }

        long total = 0;
        long activeDays = 0;
        for (Day d : days) {
            total += d.total();
            if (d.total() > 0) {
                activeDays++;
            }
        }
        return new Activity(start, n, total, activeDays, streak(days), days);
    }

    /** 连续活跃天数：今天有记录从今天算起，否则从昨天算起 */
    private static int streak(List<Day> days) {
        int i = days.size() - 1;
        if (i >= 0 && days.get(i).total() == 0) {
            i--;
        }
        int n = 0;
        while (i >= 0 && days.get(i).total() > 0) {
            n++;
            i--;
        }
        return n;
    }

    private static void count(Map<String, long[]> byDate, int slot, List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            String date = String.valueOf(value(row, "d"));
            Object c = value(row, "c");
            if (date.isEmpty() || "null".equals(date)) {
                continue;
            }
            long[] v = byDate.computeIfAbsent(date, k -> new long[2]);
            v[slot] += c instanceof Number num ? num.longValue() : 0;
        }
    }

    private static Object value(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (e.getKey().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }
}
