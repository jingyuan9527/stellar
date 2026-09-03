package com.stellar.game.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.game.entity.ConchAnswer;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 神奇海螺预设回答 Mapper
 */
public interface ConchAnswerMapper extends BaseMapper<ConchAnswer> {

    @Update("UPDATE conch_answer SET hits = COALESCE(hits, 0) + 1 WHERE id = #{id}")
    void incrHits(@Param("id") Long id);
}
