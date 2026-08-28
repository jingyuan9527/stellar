package com.stellar.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI RAG 评估候选用例（数据飞轮自动采集的中间态）：
 * 从"被点赞且带 RAG 引用"的聊天回答生成，确认后转入 {@link RagEvalCase}。
 * <p>独立成表而非给 rag_eval_case 加状态列：跑分只扫 rag_eval_case，
 * 候选项不进跑分、不污染 golden set；确认入库即复制 + 删除草稿。
 */
@Data
@TableName("rag_eval_case_draft")
public class RagEvalCaseDraft {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户问题（取自该回答对应的最近一条 user 消息） */
    private String query;

    /** 推断关联知识库ID(期望来源全为同一 KB 的 chunk 时自动填，否则空待人工确认) */
    private Long kbId;

    /** 期望命中的来源key(JSON数组文本, 如 ["memos:12","kb:3"])，由该回答 rag_refs 转换 */
    private String expectedSources;

    /** 备注(自动采集来源说明) */
    private String note;

    /** 来源 assistant 消息ID(去重用, 引用 ai_chat_message.id) */
    private Long sourceMessageId;

    private LocalDateTime createTime;
}
