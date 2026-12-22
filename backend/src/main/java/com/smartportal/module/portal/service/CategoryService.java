package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.portal.dto.CategorySaveReq;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.entity.CategoryDO;
import com.smartportal.module.portal.mapper.AppMapper;
import com.smartportal.module.portal.mapper.CategoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryMapper categoryMapper;
    private final AppMapper appMapper;

    public List<CategoryDO> listEnabled() {
        return categoryMapper.selectList(Wrappers.<CategoryDO>lambdaQuery()
                .eq(CategoryDO::getStatus, 1)
                .orderByAsc(CategoryDO::getSort)
                .orderByAsc(CategoryDO::getId));
    }

    public List<CategoryDO> listAll() {
        return categoryMapper.selectList(Wrappers.<CategoryDO>lambdaQuery()
                .orderByAsc(CategoryDO::getSort).orderByAsc(CategoryDO::getId));
    }

    @Transactional
    public CategoryDO save(CategorySaveReq req) {
        CategoryDO db = req.getId() == null ? null : categoryMapper.selectById(req.getId());
        if (db == null) {
            db = new CategoryDO();
            db.setStatus(1);
        }
        CategoryDO dup = categoryMapper.selectOne(Wrappers.<CategoryDO>lambdaQuery()
                .eq(CategoryDO::getCode, req.getCode())
                .ne(req.getId() != null, CategoryDO::getId, req.getId()));
        if (dup != null) {
            throw new BusinessException(ErrorCode.CATEGORY_EXISTS, "分类编码已存在");
        }
        db.setCode(req.getCode());
        db.setName(req.getName());
        db.setDescription(req.getDescription());
        db.setSort(req.getSort() == null ? 0 : req.getSort());
        if (req.getStatus() != null) {
            db.setStatus(req.getStatus());
        }
        if (db.getId() == null) {
            categoryMapper.insert(db);
        } else {
            categoryMapper.updateById(db);
        }
        return db;
    }

    @Transactional
    public void delete(Long id) {
        Long count = appMapper.selectCount(Wrappers.<AppDO>lambdaQuery()
                .eq(AppDO::getCategoryId, id));
        if (count != null && count > 0) {
            throw new BusinessException(ErrorCode.CATEGORY_IN_USE);
        }
        categoryMapper.deleteById(id);
    }
}
