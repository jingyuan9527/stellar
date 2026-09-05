package com.stellar.weekly.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.weekly.entity.WeeklyRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface WeeklyRecordMapper extends BaseMapper<WeeklyRecord> {

    /** 本周有速记记录的用户（去重），供周报逐用户生成。 */
    @Select("SELECT DISTINCT user_id FROM weekly_record "
            + "WHERE deleted = 0 AND record_date >= #{weekStart} AND record_date <= #{weekEnd}")
    List<Long> selectUserIdsBetween(@Param("weekStart") LocalDate weekStart,
                                    @Param("weekEnd") LocalDate weekEnd);
}
