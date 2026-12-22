package com.smartportal.module.portal.controller;

import com.smartportal.common.R;
import com.smartportal.module.portal.dto.CategorySaveReq;
import com.smartportal.module.portal.entity.CategoryDO;
import com.smartportal.module.portal.service.CategoryService;
import com.smartportal.security.RequireAdmin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "应用分类")
@RestController
@RequestMapping("/api/portal/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @Operation(summary = "分类列表")
    @GetMapping
    public R<List<CategoryDO>> list() {
        return R.ok(categoryService.listAll());
    }

    @Operation(summary = "新增/修改分类")
    @PostMapping
    @RequireAdmin
    public R<CategoryDO> save(@Valid @RequestBody CategorySaveReq req) {
        return R.ok(categoryService.save(req));
    }

    @Operation(summary = "删除分类")
    @DeleteMapping("/{id}")
    @RequireAdmin
    public R<Void> delete(@PathVariable Long id) {
        categoryService.delete(id);
        return R.ok();
    }
}
