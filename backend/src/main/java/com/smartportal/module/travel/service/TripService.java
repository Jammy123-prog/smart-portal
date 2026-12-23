package com.smartportal.module.travel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.travel.entity.TripDO;
import com.smartportal.module.travel.mapper.TripMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 出差助手：记录每次出差的起止日期、地点与事项，并按任意时间段统计。
 * 统计时，跨越时间段边界的出差只计算落在该时间段内的天数。
 */
@Service
@RequiredArgsConstructor
public class TripService {

    /** 单次出差最长两年，防止误填 */
    private static final int MAX_TRIP_DAYS = 731;
    /** 统计与导出的最大跨度（十年），按月汇总时逐月遍历 */
    private static final int MAX_RANGE_DAYS = 3661;

    public static final String TYPE_PROJECT = "project";
    public static final String TYPE_VISIT = "visit";
    public static final String TYPE_MEETING = "meeting";
    public static final String TYPE_BIZ = "biz";
    public static final String TYPE_OTHER = "other";

    /** 出差类型及其中文名称，顺序即界面上的展示顺序 */
    public static final Map<String, String> TYPES = Map.of(
            TYPE_PROJECT, "项目交付",
            TYPE_VISIT, "客户拜访",
            TYPE_MEETING, "会议培训",
            TYPE_BIZ, "商务拓展",
            TYPE_OTHER, "其他");

    private final TripMapper tripMapper;

    public record TripReq(LocalDate startDate, LocalDate endDate, String destination, String purpose, String type, String remark) {
    }

    /** 保存后的出差记录，以及与它在日期上重叠的其他出差 */
    public record TripView(TripDO trip, List<TripDO> conflicts) {
    }

    public record Destination(String destination, long trips, long days) {
    }

    public record MonthStat(String month, long trips, long days) {
    }

    public record TypeStat(String type, String label, long trips, long days) {
    }

    public record Longest(Long id, String destination, LocalDate startDate, LocalDate endDate, long days) {
    }

    /** 上一个等长时间段内的出差情况，用于对比 */
    public record Prev(long tripCount, long days) {
    }

    /**
     * 时间段内的出差统计。days 为自然日天数，workdays 为其中的工作日天数（周一至周五），
     * weekendDays 为周末天数；destinations 为去过的不同地点数量。
     */
    public record Stats(LocalDate start, LocalDate end, long tripCount, long days, long workdays, long weekendDays,
                       long destinations, double avgDays, Longest longest, List<Destination> topDestinations,
                       List<MonthStat> monthly, List<TypeStat> byType, Prev prev) {
    }

    // ---------- 记录 ----------

    public List<TripDO> list(Long userId, LocalDate start, LocalDate end, String keyword) {
        checkRange(start, end);
        LambdaQueryWrapper<TripDO> q = Wrappers.lambdaQuery(TripDO.class)
                .eq(TripDO::getUserId, userId)
                .orderByDesc(TripDO::getStartDate)
                .orderByDesc(TripDO::getId);
        // 取与时间段有交集的出差
        if (start != null) {
            q.le(TripDO::getStartDate, end).ge(TripDO::getEndDate, start);
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            q.and(w -> w.like(TripDO::getDestination, kw)
                    .or().like(TripDO::getPurpose, kw)
                    .or().like(TripDO::getRemark, kw));
        }
        return tripMapper.selectList(q);
    }

    public TripView add(Long userId, TripReq req) {
        return save(userId, null, req);
    }

    public TripView update(Long userId, Long id, TripReq req) {
        return save(userId, id, req);
    }

    public void delete(Long userId, Long id) {
        tripMapper.deleteById(own(userId, id).getId());
    }

    private TripView save(Long userId, Long id, TripReq req) {
        LocalDate start = req.startDate();
        LocalDate end = req.endDate();
        if (start == null || end == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择出发日期和返回日期");
        }
        if (end.isBefore(start)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "返回日期不能早于出发日期");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_TRIP_DAYS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单次出差最长 " + MAX_TRIP_DAYS + " 天，请检查日期");
        }
        String destination = require(req.destination(), 100, "请填写出差地点");
        String purpose = require(req.purpose(), 500, "请填写出差事项");
        String type = StringUtils.hasText(req.type()) && TYPES.containsKey(req.type().trim()) ? req.type().trim() : TYPE_OTHER;
        String remark = StringUtils.hasText(req.remark()) ? req.remark().trim() : null;
        if (remark != null && remark.length() > 2000) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "备注最长 2000 字");
        }

        TripDO t = id == null ? new TripDO() : own(userId, id);
        t.setUserId(userId);
        t.setStartDate(start);
        t.setEndDate(end);
        t.setDestination(destination);
        t.setPurpose(purpose);
        t.setType(type);
        t.setRemark(remark);
        if (id == null) {
            tripMapper.insert(t);
        } else {
            // 逐字段赋值，清空的备注也能保存为空
            tripMapper.update(null, Wrappers.<TripDO>lambdaUpdate().eq(TripDO::getId, id)
                    .set(TripDO::getStartDate, start).set(TripDO::getEndDate, end)
                    .set(TripDO::getDestination, destination).set(TripDO::getPurpose, purpose)
                    .set(TripDO::getType, type).set(TripDO::getRemark, remark));
        }
        return new TripView(t, conflicts(userId, t));
    }

    private TripDO own(Long userId, Long id) {
        TripDO t = id == null ? null : tripMapper.selectById(id);
        if (t == null || !userId.equals(t.getUserId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "出差记录不存在");
        }
        return t;
    }

    /** 与这条出差在日期上重叠的其他出差（首尾相接不算重叠） */
    private List<TripDO> conflicts(Long userId, TripDO t) {
        return list(userId, t.getStartDate(), t.getEndDate(), null).stream()
                .filter(o -> !o.getId().equals(t.getId()))
                .collect(Collectors.toList());
    }

    private static String require(String s, int max, String message) {
        if (!StringUtils.hasText(s)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, message);
        }
        String v = s.trim();
        if (v.length() > max) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, message.replace("请填写", "") + "最长 " + max + " 字");
        }
        return v;
    }

    private static void checkRange(LocalDate start, LocalDate end) {
        if (start == null && end == null) {
            return;
        }
        if (start == null || end == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请同时提供开始日期和结束日期");
        }
        if (end.isBefore(start)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "结束日期不能早于开始日期");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_RANGE_DAYS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "统计跨度最长十年");
        }
    }

    // ---------- 统计 ----------

    public Stats stats(Long userId, LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择统计的时间段");
        }
        checkRange(start, end);
        Totals cur = totals(userId, start, end);
        long length = ChronoUnit.DAYS.between(start, end) + 1;
        Totals prev = totals(userId, start.minusDays(length), start.minusDays(1));
        return new Stats(start, end, cur.tripCount, cur.days, cur.workdays, cur.weekendDays, cur.destinations.size(),
                cur.tripCount == 0 ? 0 : Math.round(cur.days * 10.0 / cur.tripCount) / 10.0, cur.longest,
                cur.topDestinations(8), cur.monthly(start, end), cur.byType(),
                new Prev(prev.tripCount, prev.days));
    }

    /** 按时间段逐条汇总出差；跨段的出差只计算段内的部分 */
    private Totals totals(Long userId, LocalDate start, LocalDate end) {
        Totals t = new Totals();
        for (TripDO trip : list(userId, start, end, null)) {
            LocalDate a = trip.getStartDate().isBefore(start) ? start : trip.getStartDate();
            LocalDate b = trip.getEndDate().isAfter(end) ? end : trip.getEndDate();
            long days = ChronoUnit.DAYS.between(a, b) + 1;
            long workdays = 0;
            // 按月汇总：次数记在段内首日所在的月份，天数按天分摊到各自所在的月份
            t.months.computeIfAbsent(a.toString().substring(0, 7), m -> new long[2])[0]++;
            for (LocalDate d = a; !d.isAfter(b); d = d.plusDays(1)) {
                DayOfWeek w = d.getDayOfWeek();
                if (w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY) {
                    workdays++;
                }
                t.months.computeIfAbsent(d.toString().substring(0, 7), m -> new long[2])[1]++;
            }
            String dest = trip.getDestination();
            t.tripCount++;
            t.days += days;
            t.workdays += workdays;
            t.weekendDays += days - workdays;
            t.destinations.put(dest, t.destinations.getOrDefault(dest, 0L) + 1);
            t.destDays.merge(dest, days, Long::sum);
            t.types.put(trip.getType(), t.types.getOrDefault(trip.getType(), 0L) + 1);
            t.typeDays.merge(trip.getType(), days, Long::sum);
            if (t.longest == null || days > t.longest.days()) {
                t.longest = new Longest(trip.getId(), dest, trip.getStartDate(), trip.getEndDate(), days);
            }
        }
        return t;
    }

    private static final class Totals {
        long tripCount;
        long days;
        long workdays;
        long weekendDays;
        Longest longest;
        final Map<String, Long> destinations = new LinkedHashMap<>();
        final Map<String, Long> destDays = new LinkedHashMap<>();
        final Map<String, long[]> months = new LinkedHashMap<>();
        final Map<String, Long> types = new LinkedHashMap<>();
        final Map<String, Long> typeDays = new LinkedHashMap<>();

        List<Destination> topDestinations(int limit) {
            // 次数多的在前，次数相同时天数多的在前
            return destinations.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                            .thenComparing(e -> -destDays.getOrDefault(e.getKey(), 0L))
                            .thenComparing(Map.Entry.comparingByKey()))
                    .limit(limit)
                    .map(e -> new Destination(e.getKey(), e.getValue(), destDays.get(e.getKey())))
                    .collect(Collectors.toList());
        }

        List<MonthStat> monthly(LocalDate start, LocalDate end) {
            List<MonthStat> out = new ArrayList<>();
            for (LocalDate m = start.withDayOfMonth(1); !m.isAfter(end); m = m.plusMonths(1)) {
                long[] v = months.getOrDefault(m.toString().substring(0, 7), new long[2]);
                out.add(new MonthStat(m.toString().substring(0, 7), v[0], v[1]));
            }
            return out;
        }

        List<TypeStat> byType() {
            return types.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                            .thenComparing(Map.Entry.comparingByKey()))
                    .map(e -> new TypeStat(e.getKey(), TYPES.getOrDefault(e.getKey(), e.getKey()), e.getValue(),
                            typeDays.get(e.getKey())))
                    .collect(Collectors.toList());
        }
    }

    // ---------- 导出 ----------

    /** 导出的文件内容与建议文件名 */
    public record CsvFile(byte[] bytes, String name) {
    }

    /** 导出时间段内的出差记录为 CSV（带 BOM，Excel 可直接打开），按出发日期升序 */
    public CsvFile exportCsv(Long userId, LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择导出的时间段");
        }
        checkRange(start, end);
        List<TripDO> trips = new ArrayList<>(list(userId, start, end, null));
        trips.sort(Comparator.comparing(TripDO::getStartDate));
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("出发日期,返回日期,天数,工作日,周末,地点,事项,类型,备注\r\n");
        for (TripDO t : trips) {
            long days = ChronoUnit.DAYS.between(t.getStartDate(), t.getEndDate()) + 1;
            long workdays = workdaysOf(t);
            sb.append(csv(t.getStartDate().toString())).append(',')
                    .append(csv(t.getEndDate().toString())).append(',')
                    .append(days).append(',')
                    .append(workdays).append(',')
                    .append(days - workdays).append(',')
                    .append(csv(t.getDestination())).append(',')
                    .append(csv(t.getPurpose())).append(',')
                    .append(csv(TYPES.getOrDefault(t.getType(), t.getType()))).append(',')
                    .append(csv(t.getRemark() == null ? "" : t.getRemark())).append("\r\n");
        }
        String name = "出差记录-" + start + "至" + end + ".csv";
        return new CsvFile(sb.toString().getBytes(StandardCharsets.UTF_8), name);
    }

    /** 整次出差中的工作日天数（不按时间段截断） */
    private static long workdaysOf(TripDO t) {
        long n = 0;
        for (LocalDate d = t.getStartDate(); !d.isAfter(t.getEndDate()); d = d.plusDays(1)) {
            DayOfWeek w = d.getDayOfWeek();
            if (w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY) {
                n++;
            }
        }
        return n;
    }

    private static String csv(String s) {
        String v = s == null ? "" : s;
        // 以公式符号开头的内容前面加单引号，避免在表格软件中被当作公式执行
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        return '"' + v.replace("\"", "\"\"") + '"';
    }
}
