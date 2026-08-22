package com.stellar.ai.service.rag;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * stellar.rag.* 配置的强类型载体：替代散落在 RagSearchService/HeuristicRouter/LlmReranker/
 * RagEvalService 四个类的 @Value，新增配置键只改本类一处。
 * 字段初始值即 application.yml 的默认值，未绑定（如纯单测）时也保持一致语义。
 */
@Data
@ConfigurationProperties(prefix = "stellar.rag")
public class RagProperties {

    /** 最终注入条数（system 片段数），也是跑分 recall@k 的 k */
    private int topK = 4;

    /** 重排前每源召回池大小（供重排挑选，> topK） */
    private int poolSize = 12;

    /** 融合后全局分数阈值：低于该 RRF 分的命中丢弃（0=不过滤） */
    private double scoreThreshold = 0.0;

    /** 是否启用 LLM 查询改写（关掉则拿原查询检索；loop 依赖改写，关掉自动退化为单轮） */
    private boolean rewriteEnabled = true;

    /** 是否启用 LLM 重排（关掉则按融合分数顺序取 top-k） */
    private boolean rerankEnabled = true;

    /** 备忘笔记源总开关 */
    private boolean memosEnabled = true;

    /** 迭代检索开关（loop；判定器每轮一次 LLM） */
    private boolean loopEnabled = true;

    /** loop 轮数上限 */
    private int loopMaxRounds = 3;

    /** 路由器开关（启发式：短查询判简单问题，不进 loop，省判定 LLM） */
    private boolean routerEnabled = true;

    /** 查询长度阈值：<= 该长度的查询视为简单问题；也是闸门的"短查询"判定线 */
    private int routerSimpleLength = 12;

    /** 混合检索开关：BM25 关键词通道与稠密向量经 RRF 融合 */
    private boolean hybridEnabled = true;

    /** 单次重排候选上限（应与 pool-size 联动，调大 pool-size 时同步调大） */
    private int rerankMaxCandidates = 12;

    /** 相关性闸门开关：短查询无触发词判闲聊，跳过整个管线 */
    private boolean retrievalGateEnabled = true;

    /** 检索触发词：短查询命中任一触发词仍判定"需要检索"（yml 逗号分隔自动绑定 List） */
    private List<String> retrievalTriggerWords = new ArrayList<>();
}
