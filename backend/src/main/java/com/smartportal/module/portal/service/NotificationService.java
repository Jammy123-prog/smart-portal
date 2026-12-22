package com.smartportal.module.portal.service;

import com.smartportal.module.model.service.QuotaService;
import com.smartportal.module.portal.entity.AppDO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 通知中心：把公告、模型费用预警、无法访问的应用汇总成一份列表 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    public static final String KIND_NOTICE = "notice";
    public static final String KIND_QUOTA = "quota";
    public static final String KIND_APP = "app";

    /**
     * 一条通知。kind 为 notice / quota / app；
     * link 为点击后跳转的门户路径，refId 为关联对象编号（应用编号）。
     */
    public record Item(String key, String kind, String title, String content, String level,
                       LocalDateTime time, boolean read, String link, Long refId) {
    }

    public record Feed(List<Item> items, int unread) {
    }

    private final NoticeService noticeService;
    private final QuotaService quotaService;
    private final AppService appService;
    private final FavoriteService favoriteService;
    private final AppHealthService healthService;

    /** 公告按发布时间倒序在前，其后是实时产生的费用预警与应用异常 */
    public Feed feed(Long userId) {
        List<Item> items = new ArrayList<>();
        int unread = 0;

        for (NoticeService.NoticeItem n : noticeService.active(userId)) {
            items.add(new Item(KIND_NOTICE + ":" + n.id(), KIND_NOTICE, n.title(), n.content(), n.level(),
                    n.createTime(), n.read(), n.link(), n.id()));
            if (!n.read()) {
                unread++;
            }
        }
        for (QuotaService.Alert a : quotaService.alerts()) {
            items.add(new Item(KIND_QUOTA + ":" + a.code(), KIND_QUOTA, "模型「" + a.name() + "」今日费用已达 " + a.percent() + "%",
                    "已产生 ¥" + a.todayCost().stripTrailingZeros().toPlainString() + "，每日上限 ¥"
                            + a.dailyLimit().stripTrailingZeros().toPlainString()
                            + (a.blocked() ? "，已停止调用" : "，达到上限后将停止调用"),
                    a.blocked() ? "danger" : "warning", LocalDateTime.now(), false, "/models", null));
            unread++;
        }
        for (AppDO app : downApps(userId)) {
            AppHealthService.Status s = healthService.latest().get(app.getId());
            String tip = Boolean.TRUE.equals(app.getLaunchable()) ? "，可在工作台一键启动" : "";
            items.add(new Item(KIND_APP + ":" + app.getId(), KIND_APP, "应用「" + app.getName() + "」无法访问",
                    (s.message() == null ? "服务未响应" : s.message()) + tip, "danger", s.time(),
                    false, "/workbench", app.getId()));
            unread++;
        }
        return new Feed(items, unread);
    }

    /** 当前用户收藏的、或配置了启动方案的应用中，探测结果为不可访问的那些 */
    public List<AppDO> downApps(Long userId) {
        Set<Long> favorites = new HashSet<>(favoriteService.appIds(userId));
        List<AppDO> out = new ArrayList<>();
        for (AppDO app : appService.listEnabled()) {
            if (!favorites.contains(app.getId()) && !Boolean.TRUE.equals(app.getLaunchable())) {
                continue;
            }
            AppHealthService.Status s = healthService.latest().get(app.getId());
            if (s != null && AppHealthService.DOWN.equals(s.state())) {
                out.add(app);
            }
        }
        return out;
    }
}
