package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.portal.entity.WidgetDO;
import com.smartportal.module.portal.mapper.WidgetMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** 工作台小组件：每个用户各自配置 */
@Service
@RequiredArgsConstructor
public class WidgetService {

    /** 支持的小组件类型；首次访问时默认放入待办与用量概览 */
    public static final String TODO = "todo";
    public static final String NOTE = "note";
    public static final String USAGE = "usage";
    public static final String BRIEFING = "briefing";
    private static final List<String> TYPES = List.of(TODO, NOTE, USAGE, BRIEFING);
    private static final List<String> DEFAULTS = List.of(TODO, USAGE);
    private static final int CONFIG_MAX = 20000;

    public record WidgetResp(Long id, String type, Integer sort, JsonNode config) {
    }

    public record WidgetReq(String type, JsonNode config) {
    }

    private final WidgetMapper widgetMapper;
    private final ObjectMapper objectMapper;

    public List<WidgetResp> list(Long userId) {
        List<WidgetDO> list = ordered(userId);
        // 仅在用户从未配置过时放入默认小组件；主动移除全部后保持为空
        if (list.isEmpty() && widgetMapper.countIncludingDeleted(userId) == 0) {
            int sort = 0;
            for (String type : DEFAULTS) {
                widgetMapper.insert(row(userId, type, sort++));
            }
            list = ordered(userId);
        }
        return toResp(list);
    }

    /** 按给定顺序整体替换当前用户的小组件；传空列表表示全部移除 */
    @Transactional
    public List<WidgetResp> save(Long userId, List<WidgetReq> reqs) {
        if (reqs == null || reqs.size() > 12) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "小组件最多 12 个");
        }
        widgetMapper.delete(Wrappers.<WidgetDO>lambdaQuery().eq(WidgetDO::getUserId, userId));
        int sort = 0;
        for (WidgetReq r : reqs) {
            if (r.type() == null || !TYPES.contains(r.type())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的小组件类型：" + r.type());
            }
            WidgetDO w = row(userId, r.type(), sort++);
            w.setConfig(toJson(r.config()));
            widgetMapper.insert(w);
        }
        return toResp(ordered(userId));
    }

    /** 更新某个小组件的配置（如笔记内容） */
    public WidgetResp updateConfig(Long userId, Long id, JsonNode config) {
        WidgetDO w = widgetMapper.selectById(id);
        if (w == null || !w.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "小组件不存在");
        }
        // updateById 会跳过空值，这里显式写入以支持清空
        widgetMapper.update(null, Wrappers.<WidgetDO>lambdaUpdate()
                .eq(WidgetDO::getId, w.getId()).set(WidgetDO::getConfig, toJson(config)));
        return toResp(List.of(w)).get(0);
    }

    private List<WidgetDO> ordered(Long userId) {
        return widgetMapper.selectList(Wrappers.<WidgetDO>lambdaQuery()
                .eq(WidgetDO::getUserId, userId)
                .orderByAsc(WidgetDO::getSort).orderByAsc(WidgetDO::getId));
    }

    private static WidgetDO row(Long userId, String type, int sort) {
        WidgetDO w = new WidgetDO();
        w.setUserId(userId);
        w.setType(type);
        w.setSort(sort);
        return w;
    }

    private String toJson(JsonNode config) {
        if (config == null || config.isNull() || config.isEmpty()) {
            return null;
        }
        String json = config.toString();
        if (json.length() > CONFIG_MAX) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "小组件内容过长，最多 2 万字符");
        }
        return json;
    }

    private List<WidgetResp> toResp(List<WidgetDO> list) {
        List<WidgetResp> out = new ArrayList<>();
        for (WidgetDO w : list) {
            out.add(new WidgetResp(w.getId(), w.getType(), w.getSort(), read(w.getConfig())));
        }
        return out;
    }

    private JsonNode read(String json) {
        if (json == null || json.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }
}
