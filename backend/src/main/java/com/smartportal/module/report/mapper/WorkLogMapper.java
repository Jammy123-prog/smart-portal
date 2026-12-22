package com.smartportal.module.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartportal.module.report.entity.WorkLogDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WorkLogMapper extends BaseMapper<WorkLogDO> {

    /** 某条来源记录已被带入的次数；包含之后被删除的记录，避免删除后重复带入 */
    @Select("SELECT COUNT(*) FROM portal_work_log WHERE user_id = #{userId} AND source_id = #{sourceId}")
    long countBySource(@Param("userId") Long userId, @Param("sourceId") Long sourceId);
}
