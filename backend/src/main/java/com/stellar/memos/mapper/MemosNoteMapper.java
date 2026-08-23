package com.stellar.memos.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.memos.entity.MemosNote;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 备忘同步笔记 Mapper
 */
public interface MemosNoteMapper extends BaseMapper<MemosNote> {

    /**
     * 回填单条笔记向量（RAG 增量向量化/全量重建共用）。
     * embedding 列仅此写路径使用，不走实体全字段更新。
     */
    @Update("UPDATE memos_note SET embedding = #{embedding} WHERE id = #{id}")
    int updateEmbedding(@Param("id") Long id, @Param("embedding") String embedding);
}
