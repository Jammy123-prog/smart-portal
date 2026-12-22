package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.entity.CategoryDO;
import com.smartportal.module.portal.mapper.AppMapper;
import com.smartportal.module.portal.mapper.CategoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 门户配置的导出 / 导入（应用与分类），用于备份与迁移 */
@Service
@RequiredArgsConstructor
public class PortalPackageService {

    public record AppPackage(String categoryCode, String name, String url, String icon, String iconBg,
                             String description, String openMode, Integer sort, Integer status) {
    }

    public record PortalPackage(List<CategoryDO> categories, List<AppPackage> apps) {
    }

    private final CategoryMapper categoryMapper;
    private final AppMapper appMapper;

    public PortalPackage export() {
        List<CategoryDO> categories = categoryMapper.selectList(Wrappers.<CategoryDO>lambdaQuery().orderByAsc(CategoryDO::getSort));
        Map<Long, String> codeOf = new HashMap<>();
        categories.forEach(c -> codeOf.put(c.getId(), c.getCode()));
        List<AppPackage> apps = appMapper.selectList(Wrappers.<AppDO>lambdaQuery().orderByAsc(AppDO::getSort)).stream()
                .map(a -> new AppPackage(codeOf.get(a.getCategoryId()), a.getName(), a.getUrl(), a.getIcon(), a.getIconBg(),
                        a.getDescription(), a.getOpenMode(), a.getSort(), a.getStatus()))
                .toList();
        // 导出时去掉主键与审计字段，便于跨环境导入
        categories.forEach(c -> {
            c.setId(null);
            c.setCreateTime(null);
            c.setUpdateTime(null);
            c.setDeleted(null);
        });
        return new PortalPackage(categories, apps);
    }

    /** 按分类编码与应用名匹配：存在则更新，不存在则新建。返回 {created, updated} */
    @Transactional
    public Map<String, Integer> importPackage(PortalPackage pkg) {
        if (pkg == null || pkg.categories() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "导入文件格式不正确");
        }
        int created = 0, updated = 0;
        Map<String, Long> idOfCode = new HashMap<>();
        for (CategoryDO c : pkg.categories()) {
            if (c.getCode() == null || c.getCode().isBlank() || c.getName() == null || c.getName().isBlank()) {
                continue;
            }
            CategoryDO db = categoryMapper.selectOne(Wrappers.<CategoryDO>lambdaQuery().eq(CategoryDO::getCode, c.getCode()));
            boolean isNew = db == null;
            if (isNew) {
                db = new CategoryDO();
                db.setCode(c.getCode());
                db.setStatus(1);
            }
            db.setName(c.getName());
            db.setDescription(c.getDescription());
            if (c.getSort() != null) {
                db.setSort(c.getSort());
            }
            if (c.getStatus() != null) {
                db.setStatus(c.getStatus());
            }
            if (isNew) {
                categoryMapper.insert(db);
                created++;
            } else {
                categoryMapper.updateById(db);
                updated++;
            }
            idOfCode.put(db.getCode(), db.getId());
        }
        if (pkg.apps() != null) {
            for (AppPackage a : pkg.apps()) {
                Long categoryId = idOfCode.get(a.categoryCode());
                if (categoryId == null || a.name() == null || a.name().isBlank() || a.url() == null || a.url().isBlank()) {
                    continue;
                }
                AppDO db = appMapper.selectOne(Wrappers.<AppDO>lambdaQuery()
                        .eq(AppDO::getCategoryId, categoryId).eq(AppDO::getName, a.name()));
                boolean isNew = db == null;
                if (isNew) {
                    db = new AppDO();
                    db.setCategoryId(categoryId);
                    db.setName(a.name());
                    db.setStatus(1);
                }
                db.setUrl(a.url());
                db.setIcon(a.icon());
                db.setIconBg(a.iconBg());
                db.setDescription(a.description());
                db.setOpenMode(a.openMode() == null || a.openMode().isBlank() ? "BLANK" : a.openMode());
                if (a.sort() != null) {
                    db.setSort(a.sort());
                }
                if (a.status() != null) {
                    db.setStatus(a.status());
                }
                if (isNew) {
                    appMapper.insert(db);
                    created++;
                } else {
                    appMapper.updateById(db);
                    updated++;
                }
            }
        }
        return Map.of("created", created, "updated", updated);
    }

}
