package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.portal.dto.AppSaveReq;
import com.smartportal.module.portal.entity.AppAccessDO;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.mapper.AppAccessMapper;
import com.smartportal.module.portal.mapper.AppMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AppService {

    private final AppMapper appMapper;
    private final AppAccessMapper accessMapper;

    public List<AppDO> listEnabledByCategory(Long categoryId) {
        return mark(appMapper.selectList(Wrappers.<AppDO>lambdaQuery()
                .eq(AppDO::getCategoryId, categoryId)
                .eq(AppDO::getStatus, 1)
                .orderByAsc(AppDO::getSort).orderByAsc(AppDO::getId)));
    }

    public List<AppDO> listAll() {
        return mark(appMapper.selectList(Wrappers.<AppDO>lambdaQuery()
                .orderByAsc(AppDO::getCategoryId)
                .orderByAsc(AppDO::getSort).orderByAsc(AppDO::getId)));
    }

    public List<AppDO> listEnabled() {
        return mark(appMapper.selectList(Wrappers.<AppDO>lambdaQuery()
                .eq(AppDO::getStatus, 1)
                .orderByAsc(AppDO::getSort).orderByAsc(AppDO::getId)));
    }

    public List<AppDO> listByIds(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return mark(appMapper.selectBatchIds(ids));
    }

    /** 关键字搜索：名称 / 描述模糊匹配 */
    public List<AppDO> search(String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.isEmpty()) {
            return List.of();
        }
        return mark(appMapper.selectList(Wrappers.<AppDO>lambdaQuery()
                .eq(AppDO::getStatus, 1)
                .and(w -> w.like(AppDO::getName, kw).or().like(AppDO::getDescription, kw))
                .orderByAsc(AppDO::getSort).orderByAsc(AppDO::getId)));
    }

    /** 按编号取应用（含已停用的），不存在时抛出异常 */
    public AppDO require(Long id) {
        AppDO app = appMapper.selectById(id);
        if (app == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "应用不存在");
        }
        return app;
    }

    /** 标记是否配置了启动方案；启动方案本身不随列表返回 */
    private static List<AppDO> mark(List<AppDO> list) {
        list.forEach(a -> a.setLaunchable(a.getLaunchConfig() != null && !a.getLaunchConfig().isBlank()));
        return list;
    }

    /** 记录一次点击访问 */
    public void recordVisit(Long userId, Long appId) {
        AppAccessDO a = new AppAccessDO();
        a.setUserId(userId);
        a.setAppId(appId);
        accessMapper.insert(a);
    }

    public record TopApp(AppDO app, long visits) {
    }

    private record Agg(Long appId, long num) {
    }

    /** 最近使用的应用（按最后访问时间倒序） */
    public List<AppDO> recent(Long userId, int limit) {
        QueryWrapper<AppAccessDO> qw = new QueryWrapper<>();
        qw.select("app_id AS appId", "MAX(create_time) AS lastTime")
                .eq("user_id", userId)
                .groupBy("app_id").orderByDesc("lastTime")
                .last("limit " + limit);
        return orderByIds(aggregate(qw, "lastTime"));
    }

    /** 某个用户近 N 天最常打开的应用 */
    public List<TopApp> topVisitedByUser(Long userId, int days, int limit) {
        QueryWrapper<AppAccessDO> qw = new QueryWrapper<>();
        qw.select("app_id AS appId", "COUNT(*) AS cnt")
                .eq("user_id", userId)
                .ge("create_time", LocalDateTime.now().minusDays(days))
                .groupBy("app_id").orderByDesc("cnt")
                .last("limit " + limit);
        List<Agg> rows = aggregate(qw, "cnt");
        Map<Long, AppDO> byId = new HashMap<>();
        listByIds(rows.stream().map(Agg::appId).toList()).forEach(a -> byId.put(a.getId(), a));
        List<TopApp> out = new ArrayList<>();
        for (Agg r : rows) {
            AppDO app = byId.get(r.appId());
            if (app != null && app.getStatus() != null && app.getStatus() == 1) {
                out.add(new TopApp(app, r.num()));
            }
        }
        return out;
    }

    /** 全站访问排行（近 N 天） */
    public List<TopApp> topVisited(int days, int limit) {
        QueryWrapper<AppAccessDO> qw = new QueryWrapper<>();
        qw.select("app_id AS appId", "COUNT(*) AS cnt")
                .ge("create_time", LocalDateTime.now().minusDays(days))
                .groupBy("app_id").orderByDesc("cnt")
                .last("limit " + limit);
        List<Agg> rows = aggregate(qw, "cnt");
        Map<Long, AppDO> byId = new HashMap<>();
        listByIds(rows.stream().map(Agg::appId).toList()).forEach(a -> byId.put(a.getId(), a));
        List<TopApp> out = new ArrayList<>();
        for (Agg r : rows) {
            AppDO app = byId.get(r.appId());
            if (app != null && app.getStatus() != null && app.getStatus() == 1) {
                out.add(new TopApp(app, r.num()));
            }
        }
        return out;
    }

    /** 执行聚合查询，按 SQL 返回顺序解析 app_id 与聚合值 */
    private List<Agg> aggregate(QueryWrapper<AppAccessDO> qw, String valueKey) {
        List<Agg> out = new ArrayList<>();
        for (Map<String, Object> row : accessMapper.selectMaps(qw)) {
            Object id = value(row, "appId");
            Object num = value(row, valueKey);
            if (id instanceof Number n) {
                out.add(new Agg(n.longValue(), num instanceof Number c ? c.longValue() : 0));
            }
        }
        return out;
    }

    private List<AppDO> orderByIds(List<Agg> rows) {
        Map<Long, AppDO> byId = new HashMap<>();
        listByIds(rows.stream().map(Agg::appId).toList()).forEach(a -> byId.put(a.getId(), a));
        List<AppDO> out = new ArrayList<>();
        for (Agg r : rows) {
            AppDO a = byId.get(r.appId());
            if (a != null && a.getStatus() != null && a.getStatus() == 1) {
                out.add(a);
            }
        }
        return out;
    }

    private static Object value(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (e.getKey().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    @Transactional
    public AppDO save(AppSaveReq req) {
        AppDO db = req.getId() == null ? null : appMapper.selectById(req.getId());
        if (db == null) {
            db = new AppDO();
            db.setStatus(1);
        }
        Long dup = appMapper.selectCount(Wrappers.<AppDO>lambdaQuery()
                .eq(AppDO::getCategoryId, req.getCategoryId())
                .eq(AppDO::getName, req.getName())
                .ne(req.getId() != null, AppDO::getId, req.getId()));
        if (dup != null && dup > 0) {
            throw new BusinessException(ErrorCode.APP_EXISTS);
        }
        db.setCategoryId(req.getCategoryId());
        db.setName(req.getName());
        db.setUrl(req.getUrl());
        db.setIcon(req.getIcon());
        db.setIconBg(req.getIconBg());
        db.setDescription(req.getDescription());
        db.setOpenMode(req.getOpenMode() == null || req.getOpenMode().isBlank() ? "BLANK" : req.getOpenMode());
        db.setSort(req.getSort() == null ? 0 : req.getSort());
        if (req.getStatus() != null) {
            db.setStatus(req.getStatus());
        }
        if (db.getId() == null) {
            appMapper.insert(db);
        } else {
            appMapper.updateById(db);
        }
        return db;
    }

    @Transactional
    public void delete(Long id) {
        appMapper.deleteById(id);
    }

    /** 只更新启动方案（已校验过的 JSON），不影响应用的其他字段 */
    @Transactional
    public void updateLaunchConfig(AppDO app) {
        appMapper.update(null, Wrappers.<AppDO>lambdaUpdate()
                .eq(AppDO::getId, app.getId())
                .set(AppDO::getLaunchConfig, app.getLaunchConfig())
                .set(AppDO::getUpdateTime, LocalDateTime.now()));
    }
}
