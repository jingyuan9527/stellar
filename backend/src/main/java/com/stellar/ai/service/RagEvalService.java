package com.stellar.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.common.BusinessException;
import com.stellar.ai.dto.RagEvalCaseDTO;
import com.stellar.ai.entity.RagEvalCase;
import com.stellar.ai.entity.RagEvalCaseDraft;
import com.stellar.ai.entity.RagEvalResult;
import com.stellar.ai.entity.RagFeedback;
import com.stellar.ai.entity.AiChatMessage;
import com.stellar.ai.entity.AiKnowledgeChunk;
import com.stellar.ai.mapper.RagEvalCaseMapper;
import com.stellar.ai.mapper.RagEvalCaseDraftMapper;
import com.stellar.ai.mapper.RagEvalResultMapper;
import com.stellar.ai.mapper.RagFeedbackMapper;
import com.stellar.ai.mapper.AiChatMessageMapper;
import com.stellar.ai.mapper.AiKnowledgeChunkMapper;
import com.stellar.ai.service.rag.RagHit;
import com.stellar.ai.service.rag.RagProperties;
import com.stellar.ai.service.rag.RagSearchService;
import com.stellar.ai.service.rag.RetrievalResult;
import com.stellar.ai.vo.RagEvalRunVO;
import com.stellar.ai.vo.RagEvalRunVO.RagEvalDetailVO;
import com.stellar.ai.vo.RagEvalRunVO.RagEvalHitVO;
import com.stellar.ai.vo.RagFeedbackVO;
import com.stellar.ai.vo.RagSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * RAG 数据飞轮（期4）：golden set 评估用例 CRUD、离线跑分（纯检索路径 recall@k，不开 LLM）、
 * bad case 复盘（反馈分页带消息快照）。
 * <p>跑分用 {@link RagSearchService#searchTopK} 与线上检索路径共享 RRF 融合逻辑，
 * 保证"评估的数字 = 线上召回能力的数字"（改分块/阈值/融合后跑分防回归）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagEvalService {

    private final RagEvalCaseMapper caseMapper;
    private final RagEvalResultMapper resultMapper;
    private final RagFeedbackMapper feedbackMapper;
    private final AiChatMessageMapper messageMapper;
    private final RagSearchService ragSearchService;
    private final ObjectMapper objectMapper;
    private final RagProperties props;
    private final RagEvalCaseDraftMapper draftMapper;
    private final AiKnowledgeChunkMapper chunkMapper;

    private static final DateTimeFormatter RUN_TS = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    // ===== 评估用例 CRUD =====

    public Page<RagEvalCase> pageCases(int pageNum, int pageSize) {
        return caseMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<RagEvalCase>().orderByAsc(RagEvalCase::getId));
    }

    public void createCase(RagEvalCaseDTO dto) {
        RagEvalCase c = new RagEvalCase();
        c.setQuery(dto.getQuery().trim());
        c.setKbId(dto.getKbId());
        c.setExpectedSources(toJson(dto.getExpectedSources()));
        c.setNote(dto.getNote());
        c.setCreateTime(LocalDateTime.now());
        c.setUpdateTime(LocalDateTime.now());
        caseMapper.insert(c);
        log.info("[RAG评估] 新增用例 id={} query={}", c.getId(), c.getQuery());
    }

    public void updateCase(RagEvalCaseDTO dto) {
        RagEvalCase c = caseMapper.selectById(dto.getId());
        if (c == null) {
            throw new BusinessException("评估用例不存在");
        }
        c.setQuery(dto.getQuery().trim());
        c.setKbId(dto.getKbId());
        c.setExpectedSources(toJson(dto.getExpectedSources()));
        c.setNote(dto.getNote());
        c.setUpdateTime(LocalDateTime.now());
        caseMapper.updateById(c);
        log.info("[RAG评估] 更新用例 id={} query={}", c.getId(), c.getQuery());
    }

    public void deleteCase(Long id) {
        // 保留历史跑分结果（只删用例定义）
        caseMapper.deleteById(id);
        log.info("[RAG评估] 删除用例 id={}", id);
    }

    // ===== 跑分 =====

    /**
     * 跑分（默认纯检索路径）。
     */
    public RagEvalRunVO runEvaluation() {
        return runEvaluation("retrieval");
    }

    /**
     * 跑分：对全部评估用例算 recall@k（期望来源命中率）并按批次落 rag_eval_result 供回归对比。
     *
     * @param mode retrieval=纯检索路径（不改写/不重排/不开 loop，不调 LLM，秒级）；
     *             full=完整管线（改写/混合检索/重排/loop，与线上行为一致但每条用例会调 LLM，较慢）
     */
    public RagEvalRunVO runEvaluation(String mode) {
        boolean full = "full".equalsIgnoreCase(mode);
        if (!full && !"retrieval".equalsIgnoreCase(mode)) {
            throw new BusinessException("mode 仅支持 retrieval/full");
        }
        List<RagEvalCase> cases = caseMapper.selectList(
                new LambdaQueryWrapper<RagEvalCase>().orderByAsc(RagEvalCase::getId));
        if (cases.isEmpty()) {
            throw new BusinessException("评估集为空，先添加评估用例再跑分");
        }
        String runId = "R" + LocalDateTime.now().format(RUN_TS)
                + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
        long start = System.currentTimeMillis();
        int passCount = 0, failCount = 0;
        double recallSum = 0;
        List<RagEvalDetailVO> details = new ArrayList<>(cases.size());
        LocalDateTime now = LocalDateTime.now();

        for (RagEvalCase c : cases) {
            List<String> expected = parseSources(c.getExpectedSources());
            // full 走 searchFull：完整管线但不吃相关性闸门（评估用例都是显式检索意图，短 query 不该被跳过）
            RetrievalResult rr = full
                    ? ragSearchService.searchFull(c.getQuery(), c.getKbId(), true, null)
                    : ragSearchService.searchTopK(c.getQuery(), c.getKbId(), true, props.getTopK());
            Set<String> topKeys = new HashSet<>();
            List<RagEvalHitVO> hitVOs = new ArrayList<>(rr.hits().size());
            for (RagHit h : rr.hits()) {
                topKeys.add(h.source() + ":" + h.sourceKey());
                hitVOs.add(new RagEvalHitVO(h.source(), h.title(), h.url(), h.score()));
            }
            long hit = expected.stream().filter(topKeys::contains).count();
            double recall = expected.isEmpty() ? 0 : (double) hit / expected.size();
            boolean pass = hit > 0;
            if (pass) {
                passCount++;
            } else {
                failCount++;
            }
            recallSum += recall;

            RagEvalResult r = new RagEvalResult();
            r.setRunId(runId);
            r.setCaseId(c.getId());
            r.setQuery(c.getQuery());
            r.setTopHits(toJson(hitVOs));
            r.setPass(pass ? 1 : 0);
            r.setRecall(recall);
            r.setMode(full ? "full" : "retrieval");
            r.setCreateTime(now);
            resultMapper.insert(r);

            details.add(new RagEvalDetailVO(c.getId(), c.getQuery(), pass, recall, hitVOs));
        }
        double recallAvg = cases.isEmpty() ? 0 : recallSum / cases.size();
        log.info("[RAG评估] 跑分完成 runId={} mode={} total={} pass={} fail={} recallAvg={} 耗时={}ms",
                runId, full ? "full" : "retrieval", cases.size(), passCount, failCount,
                String.format("%.4f", recallAvg), System.currentTimeMillis() - start);
        return new RagEvalRunVO(runId, full ? "full" : "retrieval", cases.size(), passCount, failCount,
                Math.round(recallAvg * 10000) / 10000.0, details);
    }

    /** 某次跑分批次的全部结果（供前端按 runId 回看/对比）。 */
    public List<RagEvalResult> getRunResults(String runId) {
        return resultMapper.selectList(new LambdaQueryWrapper<RagEvalResult>()
                .eq(RagEvalResult::getRunId, runId)
                .orderByAsc(RagEvalResult::getId));
    }

    /** 最近的跑分批次（去重、按时间倒序），供前端下拉回看历史跑分。 */
    public List<String> listRecentRuns(int limit) {
        List<Object> objs = resultMapper.selectObjs(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<RagEvalResult>()
                .select("run_id")
                .groupBy("run_id")
                .orderByDesc("MAX(create_time)")
                .last("LIMIT " + Math.max(1, limit)));
        return objs.stream().filter(java.util.Objects::nonNull).map(String::valueOf).toList();
    }

    // ===== 候选自动采集（数据飞轮：点赞回答 → 草稿 → 确认转 golden set）=====

    /** 单次采集上限：防止历史点赞积累过多时一次全量扫描拖垮接口 */
    private static final int COLLECT_LIMIT = 500;

    /**
     * 一键采集：把"被点赞（value=1）且带 RAG 引用"的 assistant 消息自动生成为候选用例。
     * <p>query = 该回答前最近的一条 user 消息；期望来源 = 当时的 rag_refs（回答实际召回并注入的资料，
     * 比人工标注更贴合线上行为）；kbId 按期望来源反推（全部 kb: 来源同属一个知识库时自动填，否则空待人工确认）。
     * <p>以 source_message_id 唯一去重：同一回答只生成一次，重复采集自动跳过；无 user 问题/无引用的跳过。
     *
     * @return 本次新增草稿数
     */
    public int collectDrafts() {
        // 1. 点赞的反馈 → 被评价的 assistant 消息 id
        List<RagFeedback> liked = feedbackMapper.selectList(new LambdaQueryWrapper<RagFeedback>()
                .eq(RagFeedback::getValue, 1)
                .orderByDesc(RagFeedback::getCreateTime)
                .last("LIMIT " + COLLECT_LIMIT));
        if (liked.isEmpty()) {
            log.info("[RAG评估] 采集候选：无点赞反馈，跳过");
            return 0;
        }
        List<Long> messageIds = liked.stream().map(RagFeedback::getMessageId).distinct().toList();
        // 2. 取带 RAG 引用的 assistant 消息
        List<AiChatMessage> assistants = messageMapper.selectList(new LambdaQueryWrapper<AiChatMessage>()
                .in(AiChatMessage::getId, messageIds)
                .eq(AiChatMessage::getRole, "assistant")
                .isNotNull(AiChatMessage::getRagRefs)
                .orderByAsc(AiChatMessage::getId));
        if (assistants.isEmpty()) {
            log.info("[RAG评估] 采集候选：点赞回答均无 RAG 引用，跳过");
            return 0;
        }
        // 3. 已采集过的 messageId 去重
        List<Long> existingIds = draftMapper.selectList(new LambdaQueryWrapper<RagEvalCaseDraft>()
                        .in(RagEvalCaseDraft::getSourceMessageId,
                                assistants.stream().map(AiChatMessage::getId).toList()))
                .stream().map(RagEvalCaseDraft::getSourceMessageId).toList();
        Set<Long> seen = new HashSet<>(existingIds);

        int added = 0;
        for (AiChatMessage assistant : assistants) {
            if (seen.contains(assistant.getId())) {
                continue;
            }
            try {
                RagEvalCaseDraft draft = buildDraft(assistant);
                if (draft == null) {
                    continue;
                }
                draftMapper.insert(draft);
                seen.add(assistant.getId());
                added++;
            } catch (Exception e) {
                log.warn("[RAG评估] 采集候选失败 msgId={}: {}", assistant.getId(), e.getMessage());
            }
        }
        log.info("[RAG评估] 采集候选完成 点赞={} 带引用={} 新增={}", liked.size(), assistants.size(), added);
        return added;
    }

    /** 由一条 assistant 消息构建草稿；无可用 user 问题或引用解析为空时返回 null（跳过）。 */
    private RagEvalCaseDraft buildDraft(AiChatMessage assistant) {
        List<RagSource> refs = assistant.getRefs();
        if (refs.isEmpty()) {
            return null;
        }
        // 该回答前最近的一条 user 消息（同会话、id 更小者为先，不依赖时间精度）
        List<AiChatMessage> prev = messageMapper.selectList(new LambdaQueryWrapper<AiChatMessage>()
                .eq(AiChatMessage::getSessionId, assistant.getSessionId())
                .eq(AiChatMessage::getRole, "user")
                .lt(AiChatMessage::getId, assistant.getId())
                .orderByDesc(AiChatMessage::getId)
                .last("LIMIT 1"));
        String query = prev.isEmpty() ? null : prev.get(0).getContent();
        if (!StringUtils.hasText(query)) {
            return null;
        }
        // 期望来源：rag_refs → "source:sourceKey"，去重保序
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (RagSource r : refs) {
            if (StringUtils.hasText(r.source()) && StringUtils.hasText(r.sourceKey())) {
                keys.add(r.source() + ":" + r.sourceKey());
            }
        }
        if (keys.isEmpty()) {
            return null;
        }
        RagEvalCaseDraft draft = new RagEvalCaseDraft();
        draft.setQuery(query.trim());
        draft.setKbId(inferKbId(keys));
        draft.setExpectedSources(toJson(new ArrayList<>(keys)));
        draft.setNote("自动采集自被点赞的回答（消息 #" + assistant.getId() + "），期望来源为该回答实际引用的资料");
        draft.setSourceMessageId(assistant.getId());
        return draft;
    }

    /**
     * 由期望来源推断知识库 id：仅当全部 kb: 来源对应的 chunk 属于同一个知识库时返回该 id，
     * 否则返回 null（混合来源/纯备忘/反查失败均待人工确认——跑分时 kbId 为空只检索备忘源）。
     */
    private Long inferKbId(Set<String> keys) {
        List<Long> chunkIds = keys.stream()
                .filter(k -> k.startsWith("kb:"))
                .map(k -> parseChunkId(k.substring(3)))
                .filter(java.util.Objects::nonNull)
                .toList();
        if (chunkIds.isEmpty()) {
            return null;
        }
        List<AiKnowledgeChunk> chunks = chunkMapper.selectBatchIds(chunkIds);
        Set<Long> kbIds = new HashSet<>();
        for (AiKnowledgeChunk c : chunks) {
            if (c.getKbId() != null) {
                kbIds.add(c.getKbId());
            }
        }
        return kbIds.size() == 1 ? kbIds.iterator().next() : null;
    }

    private static Long parseChunkId(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 候选用例分页。 */
    public Page<RagEvalCaseDraft> pageDrafts(int pageNum, int pageSize) {
        return draftMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<RagEvalCaseDraft>().orderByDesc(RagEvalCaseDraft::getId));
    }

    /** 删除单条候选草稿（误采集/低质量候选清理）。 */
    public void deleteDraft(Long id) {
        draftMapper.deleteById(id);
        log.info("[RAG评估] 删除候选草稿 id={}", id);
    }

    /**
     * 确认入库：批量把候选草稿复制为正式评估用例后删除草稿（事务保证要么全成功要么全回滚）。
     * 已不在草稿表的 id 自动跳过；返回实际入库数。
     */
    @Transactional(rollbackFor = Exception.class)
    public int confirmDrafts(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        List<RagEvalCaseDraft> drafts = draftMapper.selectBatchIds(ids);
        int confirmed = 0;
        for (RagEvalCaseDraft d : drafts) {
            if (!StringUtils.hasText(d.getQuery()) || !StringUtils.hasText(d.getExpectedSources())) {
                log.warn("[RAG评估] 候选草稿数据不完整，跳过 id={}", d.getId());
                continue;
            }
            RagEvalCase c = new RagEvalCase();
            c.setQuery(d.getQuery());
            c.setKbId(d.getKbId());
            c.setExpectedSources(d.getExpectedSources());
            c.setNote(d.getNote());
            c.setCreateTime(LocalDateTime.now());
            c.setUpdateTime(LocalDateTime.now());
            caseMapper.insert(c);
            draftMapper.deleteById(d.getId());
            confirmed++;
        }
        log.info("[RAG评估] 候选确认入库 请求={} 有效={} 入库={}", ids.size(), drafts.size(), confirmed);
        return confirmed;
    }

    // ===== bad case 复盘（反馈分页，带消息快照）=====

    /**
     * 反馈分页（value 过滤，如 -1=坏样本），联查消息 content 与 RAG 引用，
     * 供复盘"哪些回答被认为没用 + 当时召回了什么资料"。
     */
    public Page<RagFeedbackVO> pageFeedback(Integer value, int pageNum, int pageSize) {
        LambdaQueryWrapper<RagFeedback> w = new LambdaQueryWrapper<>();
        if (value != null) {
            w.eq(RagFeedback::getValue, value);
        }
        w.orderByDesc(RagFeedback::getCreateTime);
        Page<RagFeedback> page = feedbackMapper.selectPage(new Page<>(pageNum, pageSize), w);

        Map<Long, AiChatMessage> msgMap = new HashMap<>();
        List<Long> msgIds = page.getRecords().stream().map(RagFeedback::getMessageId)
                .distinct().toList();
        if (!msgIds.isEmpty()) {
            messageMapper.selectBatchIds(msgIds)
                    .forEach(m -> msgMap.put(m.getId(), m));
        }
        Page<RagFeedbackVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        List<RagFeedbackVO> vos = new ArrayList<>(page.getRecords().size());
        for (RagFeedback fb : page.getRecords()) {
            AiChatMessage m = msgMap.get(fb.getMessageId());
            vos.add(new RagFeedbackVO(fb.getId(), fb.getMessageId(), fb.getValue(), fb.getComment(),
                    fb.getSubjectType(), fb.getSubjectId(),
                    m == null ? null : m.getContent(),
                    m == null ? List.of() : m.getRefs(),
                    fb.getCreateTime()));
        }
        voPage.setRecords(vos);
        return voPage;
    }

    // ===== 内部 =====

    private String toJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (Exception e) {
            throw new BusinessException("序列化失败: " + e.getMessage());
        }
    }

    private List<String> parseSources(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<String> list = objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
            return list == null ? new ArrayList<>() : list;
        } catch (Exception e) {
            log.warn("[RAG评估] expected_sources 解析失败，按空处理: {}", json);
            return new ArrayList<>();
        }
    }
}