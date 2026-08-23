package com.stellar.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.ai.entity.AiChatSession;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

public interface AiChatSessionMapper extends BaseMapper<AiChatSession> {

    /**
     * 待整理记忆的会话 id：登录用户、未逻辑删除、近 7 天活跃、尚无存活记忆。
     * NOT EXISTS 跨表条件无法用单表 wrapper 表达，SQL 收敛在 Mapper 层（含 deleted=0 过滤）。
     */
    @Select("SELECT s.id FROM ai_chat_session s "
            + "WHERE s.subject_type = 'account' AND s.deleted = 0 "
            + "AND s.update_time > #{since} "
            + "AND NOT EXISTS (SELECT 1 FROM ai_memory m WHERE m.source_session_id = s.id AND m.deleted = 0) "
            + "ORDER BY s.update_time ASC LIMIT 50")
    List<Long> selectSummarizableSessionIds(@Param("since") LocalDateTime since);
}
