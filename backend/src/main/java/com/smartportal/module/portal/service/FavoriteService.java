package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.module.portal.entity.FavoriteDO;
import com.smartportal.module.portal.mapper.FavoriteMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FavoriteService {

    private final FavoriteMapper favoriteMapper;

    public List<Long> appIds(Long userId) {
        return favoriteMapper.selectList(Wrappers.<FavoriteDO>lambdaQuery()
                        .eq(FavoriteDO::getUserId, userId).orderByDesc(FavoriteDO::getId))
                .stream().map(FavoriteDO::getAppId).toList();
    }

    /** 返回操作后是否为收藏状态 */
    @Transactional
    public boolean toggle(Long userId, Long appId) {
        FavoriteDO exists = favoriteMapper.selectOne(Wrappers.<FavoriteDO>lambdaQuery()
                .eq(FavoriteDO::getUserId, userId).eq(FavoriteDO::getAppId, appId));
        if (exists != null) {
            favoriteMapper.deleteById(exists.getId());
            return false;
        }
        FavoriteDO f = new FavoriteDO();
        f.setUserId(userId);
        f.setAppId(appId);
        favoriteMapper.insert(f);
        return true;
    }

    public void remove(Long userId, Long appId) {
        favoriteMapper.delete(Wrappers.<FavoriteDO>lambdaQuery()
                .eq(FavoriteDO::getUserId, userId).eq(FavoriteDO::getAppId, appId));
    }
}
