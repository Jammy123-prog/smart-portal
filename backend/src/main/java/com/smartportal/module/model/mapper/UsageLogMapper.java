package com.smartportal.module.model.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartportal.module.model.entity.UsageLogDO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UsageLogMapper extends BaseMapper<UsageLogDO> {
}
