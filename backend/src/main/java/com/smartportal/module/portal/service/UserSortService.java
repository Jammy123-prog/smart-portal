package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.entity.UserAppSortDO;
import com.smartportal.module.portal.mapper.AppMapper;
import com.smartportal.module.portal.mapper.UserAppSortMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** 用户个人的宫格排序 */
@Service
@RequiredArgsConstructor
public class UserSortService {

    private final UserAppSortMapper sortMapper;
    private final AppMapper appMapper;

    /** 当前用户的自定义顺序：appId -> 序号 */
    public Map<Long, Integer> orderOf(Long userId) {
        Map<Long, Integer> out = new HashMap<>();
        sortMapper.selectList(Wrappers.<UserAppSortDO>lambdaQuery()
                        .eq(UserAppSortDO::getUserId, userId))
                .forEach(s -> out.put(s.getAppId(), s.getSortNo()));
        return out;
    }

    /** 按给定顺序保存（只影响这些应用；不存在或重复的应用会被忽略） */
    @Transactional
    public void save(Long userId, List<Long> appIds) {
        if (appIds == null || appIds.isEmpty()) {
            return;
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>(appIds);
        ids.retainAll(appMapper.selectBatchIds(ids).stream().map(AppDO::getId).toList());
        if (ids.isEmpty()) {
            return;
        }
        sortMapper.delete(Wrappers.<UserAppSortDO>lambdaQuery()
                .eq(UserAppSortDO::getUserId, userId).in(UserAppSortDO::getAppId, ids));
        int no = 0;
        for (Long appId : ids) {
            UserAppSortDO s = new UserAppSortDO();
            s.setUserId(userId);
            s.setAppId(appId);
            s.setSortNo(no++);
            sortMapper.insert(s);
        }
    }

    /** 恢复某个分组内全部应用的默认顺序 */
    @Transactional
    public void reset(Long userId, Long categoryId) {
        List<Long> ids = appMapper.selectList(Wrappers.<AppDO>lambdaQuery()
                        .select(AppDO::getId).eq(AppDO::getCategoryId, categoryId))
                .stream().map(AppDO::getId).toList();
        if (ids.isEmpty()) {
            return;
        }
        sortMapper.delete(Wrappers.<UserAppSortDO>lambdaQuery()
                .eq(UserAppSortDO::getUserId, userId).in(UserAppSortDO::getAppId, ids));
    }
}
