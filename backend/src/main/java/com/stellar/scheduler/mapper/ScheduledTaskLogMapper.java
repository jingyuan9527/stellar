package com.stellar.scheduler.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.scheduler.entity.ScheduledTaskLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ScheduledTaskLogMapper extends BaseMapper<ScheduledTaskLog> {
}
