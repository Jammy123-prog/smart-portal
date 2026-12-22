package com.smartportal.common;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;
import java.util.function.Function;

@Data
@Schema(description = "分页结果")
public class PageResult<T> {

    @Schema(description = "当前页号")
    private long page;

    @Schema(description = "每页条数")
    private long pageSize;

    @Schema(description = "总条数")
    private long total;

    @Schema(description = "数据列表")
    private List<T> list;

    public static <T> PageResult<T> of(IPage<T> p) {
        return of(p.getCurrent(), p.getSize(), p.getTotal(), p.getRecords());
    }

    public static <T> PageResult<T> empty(long page, long pageSize) {
        return of(page, pageSize, 0, List.of());
    }

    public static <S, T> PageResult<T> of(IPage<S> p, Function<S, T> mapper) {
        return of(p.getCurrent(), p.getSize(), p.getTotal(), p.getRecords().stream().map(mapper).toList());
    }

    private static <T> PageResult<T> of(long page, long pageSize, long total, List<T> list) {
        PageResult<T> r = new PageResult<>();
        r.page = page;
        r.pageSize = pageSize;
        r.total = total;
        r.list = list;
        return r;
    }
}
