package com.smartportal.module.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartportal.module.report.entity.ReportTemplateDO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReportTemplateMapper extends BaseMapper<ReportTemplateDO> {

    /** 物理删除：模板文件不需要保留历史，避免占用存储 */
    @Delete("DELETE FROM portal_report_template WHERE id = #{id}")
    int purge(@Param("id") Long id);
}
