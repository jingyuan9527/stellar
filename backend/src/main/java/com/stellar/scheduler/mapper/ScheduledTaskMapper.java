package com.stellar.scheduler.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.scheduler.entity.ScheduledTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ScheduledTaskMapper extends BaseMapper<ScheduledTask> {

    /** 到期待执行任务：启用且下次执行时间已到。 */
    @Select("SELECT * FROM scheduled_task "
            + "WHERE deleted = 0 AND enabled = 1 AND next_run <= #{now} "
            + "ORDER BY next_run ASC")
    List<ScheduledTask> selectDue(@Param("now") LocalDateTime now);

    /** 统计指定类型的任务总数（含已删除墓碑），供任务播种判断「曾经播种过」。 */
    @Select("SELECT COUNT(*) FROM scheduled_task WHERE type = #{type}")
    long countByTypeIncludingDeleted(@Param("type") String type);
}
