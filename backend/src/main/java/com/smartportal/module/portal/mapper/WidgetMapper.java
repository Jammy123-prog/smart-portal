package com.smartportal.module.portal.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartportal.module.portal.entity.WidgetDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WidgetMapper extends BaseMapper<WidgetDO> {

    /** 含已删除记录的总数，用来判断用户是否配置过小组件 */
    @Select("SELECT COUNT(*) FROM portal_widget WHERE user_id = #{userId}")
    long countIncludingDeleted(@Param("userId") Long userId);
}
