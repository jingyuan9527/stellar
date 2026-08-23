package com.stellar.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.ai.entity.AiKnowledgeChunk;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface AiKnowledgeChunkMapper extends BaseMapper<AiKnowledgeChunk> {

    /** 清空该 KB 全部分块向量（切换 embedding 模型时旧维度向量不兼容） */
    @Update("UPDATE ai_knowledge_chunk SET embedding = NULL WHERE kb_id = #{kbId}")
    int clearEmbeddingByKbId(@Param("kbId") Long kbId);

    /** 回填单条分块向量（向量化编排共用） */
    @Update("UPDATE ai_knowledge_chunk SET embedding = #{embedding} WHERE id = #{id}")
    int updateEmbedding(@Param("id") Long id, @Param("embedding") String embedding);

    /** 该 KB 全部文档来源名（分块管理页"更新文档"下拉用） */
    @Select("SELECT DISTINCT source_name FROM ai_knowledge_chunk WHERE kb_id = #{kbId} "
            + "AND source_name IS NOT NULL ORDER BY source_name")
    List<String> selectDistinctSources(@Param("kbId") Long kbId);
}
