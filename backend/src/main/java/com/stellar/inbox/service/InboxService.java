package com.stellar.inbox.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.common.BusinessException;
import com.stellar.inbox.dto.InboxCaptureDTO;
import com.stellar.inbox.dto.InboxQueryDTO;
import com.stellar.inbox.dto.InboxUpdateDTO;
import com.stellar.inbox.entity.InboxNote;
import com.stellar.inbox.mapper.InboxNoteMapper;
import com.stellar.inbox.vo.InboxNoteVO;
import com.stellar.inbox.vo.InboxStatsVO;
import com.stellar.infra.RedisMutex;
import com.stellar.infra.SubjectUtils;
import com.stellar.memos.client.MemosApiClient;
import com.stellar.memos.service.MemosService;
import com.stellar.memos.service.MemosTagCodec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 收集箱编排：丢入（事务提交后异步 AI 整理）、分页/统计、审核编辑、重新整理、推送 Memos、删除。
 * <p>整模块仅管理员使用（Controller @AdminOnly），Memos 推送目标为站主自己的 Memos 实例。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InboxService {

    /** GitHub 仓库地址（owner/repo 形态） */
    private static final Pattern GITHUB_REPO = Pattern.compile(
            "https?://(www\\.)?github\\.com/[\\w.-]+/[\\w.-]+.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL_PATTERN = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);

    /** 单条推送互斥 key 前缀（防双击并发双推） */
    private static final String PUSH_LOCK_KEY = "stellar:inbox:push:";

    private final InboxNoteMapper inboxNoteMapper;
    private final InboxAiService inboxAiService;
    private final MemosService memosService;
    private final MemosApiClient memosApiClient;
    private final RedisMutex redisMutex;

    // ===== 丢入 / 整理 =====

    /**
     * 丢入内容：落库（整理中）→ 事务提交后异步 AI 整理。
     * <p>必须 afterCommit 触发，否则异步线程 selectById 读不到未提交行而静默跳过
     * （见 docs/guide/gotchas.md「事务未提交就发异步任务」）。
     */
    @Transactional
    public InboxNoteVO capture(InboxCaptureDTO dto) {
        InboxNote note = new InboxNote();
        note.setRawContent(dto.getContent().trim());
        note.setStatus(InboxNote.STATUS_ORGANIZING);
        note.setModelId(dto.getModelId());
        note.setCreateTime(LocalDateTime.now());
        note.setUpdateTime(LocalDateTime.now());
        inboxNoteMapper.insert(note);
        log.info("[收集箱] 丢入 id={} contentType={} len={}",
                note.getId(), deriveContentType(note.getRawContent()), note.getRawContent().length());

        String[] subject = resolveSubject();
        afterCommit(() -> inboxAiService.organizeAsync(note.getId(), subject[0], subject[1]));
        return toVO(note);
    }

    /** 重新整理：仅待整理/待审核/失败可重试；沿用行内 modelId。 */
    @Transactional
    public InboxNoteVO reorganize(Long id) {
        InboxNote note = requireNote(id);
        if (note.getStatus() == InboxNote.STATUS_ORGANIZING) {
            throw new BusinessException("整理中，请稍候");
        }
        if (note.getStatus() == InboxNote.STATUS_PUSHED) {
            throw new BusinessException("已推送的笔记不能重新整理");
        }
        note.setStatus(InboxNote.STATUS_ORGANIZING);
        note.setErrorMsg(null);
        note.setUpdateTime(LocalDateTime.now());
        inboxNoteMapper.updateById(note);
        String[] subject = resolveSubject();
        afterCommit(() -> inboxAiService.organizeAsync(note.getId(), subject[0], subject[1]));
        log.info("[收集箱] 重新整理 id={}", id);
        return toVO(note);
    }

    // ===== 查询 =====

    /** 分页：状态过滤 + 关键字多词 AND 命中原始内容/标题/整理正文/标签。 */
    public Page<InboxNoteVO> page(InboxQueryDTO query) {
        LambdaQueryWrapper<InboxNote> wrapper = new LambdaQueryWrapper<>();
        if (query.getStatus() != null) {
            if (query.getStatus() == 0 || query.getStatus() == 1) {
                // 整理中 = 0/1 两态合并过滤
                wrapper.in(InboxNote::getStatus, InboxNote.STATUS_PENDING, InboxNote.STATUS_ORGANIZING);
            } else {
                wrapper.eq(InboxNote::getStatus, query.getStatus());
            }
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String[] words = query.getKeyword().trim().split("[\\s,，、;；]+");
            wrapper.and(w -> {
                for (String word : words) {
                    if (word.isBlank()) {
                        continue;
                    }
                    w.and(inner -> inner.like(InboxNote::getRawContent, word)
                            .or().like(InboxNote::getTitle, word)
                            .or().like(InboxNote::getOrganizedContent, word)
                            .or().like(InboxNote::getTags, word));
                }
            });
        }
        wrapper.orderByDesc(InboxNote::getCreateTime);
        Page<InboxNote> page = inboxNoteMapper.selectPage(
                new Page<>(query.getPageNum(), query.getPageSize()), wrapper);
        Page<InboxNoteVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream().map(this::toVO).collect(Collectors.toList()));
        return voPage;
    }

    /** 各状态计数（前端过滤 tabs 徽标）。 */
    public InboxStatsVO stats() {
        InboxStatsVO vo = new InboxStatsVO();
        vo.setTotal(inboxNoteMapper.selectCount(null));
        vo.setOrganizing(inboxNoteMapper.selectCount(new LambdaQueryWrapper<InboxNote>()
                .in(InboxNote::getStatus, InboxNote.STATUS_PENDING, InboxNote.STATUS_ORGANIZING)));
        vo.setReview(inboxNoteMapper.selectCount(new LambdaQueryWrapper<InboxNote>()
                .eq(InboxNote::getStatus, InboxNote.STATUS_REVIEW)));
        vo.setFailed(inboxNoteMapper.selectCount(new LambdaQueryWrapper<InboxNote>()
                .eq(InboxNote::getStatus, InboxNote.STATUS_FAILED)));
        vo.setPushed(inboxNoteMapper.selectCount(new LambdaQueryWrapper<InboxNote>()
                .eq(InboxNote::getStatus, InboxNote.STATUS_PUSHED)));
        return vo;
    }

    // ===== 审核 / 推送 / 删除 =====

    /** 审核编辑：仅待审核/失败可编辑（整理中防 AI 结果覆盖竞态，已推送锁定）。 */
    @Transactional
    public InboxNoteVO update(Long id, InboxUpdateDTO dto) {
        InboxNote note = requireNote(id);
        if (note.getStatus() == InboxNote.STATUS_ORGANIZING || note.getStatus() == InboxNote.STATUS_PENDING) {
            throw new BusinessException("整理中，请稍候");
        }
        if (note.getStatus() == InboxNote.STATUS_PUSHED) {
            throw new BusinessException("已推送的笔记不能编辑");
        }
        note.setTitle(dto.getTitle());
        note.setIntent(dto.getIntent());
        note.setTags(dto.getTags() == null ? null : MemosTagCodec.joinTags(dto.getTags()));
        note.setOrganizedContent(dto.getOrganizedContent());
        note.setUpdateTime(LocalDateTime.now());
        inboxNoteMapper.updateById(note);
        return toVO(note);
    }

    /**
     * 推送到远端 Memos：笔记 = 原始内容 + 分隔线 + 整理正文，#标签 追加末尾（Memos 惯例）。
     * <p>RedisMutex 短锁防双击双推；失败保持待审核、error_msg 记录原因。
     */
    public InboxNoteVO push(Long id) {
        InboxNote note = requireNote(id);
        if (note.getStatus() == InboxNote.STATUS_PUSHED) {
            throw new BusinessException("该笔记已推送（uid=" + note.getRemoteUid() + "）");
        }
        if (note.getStatus() != InboxNote.STATUS_REVIEW) {
            throw new BusinessException("仅待审核状态的笔记可推送");
        }
        if (!StringUtils.hasText(note.getOrganizedContent())) {
            throw new BusinessException("整理正文为空，请先编辑补充");
        }
        MemosService.CheckConfig cfg = memosService.loadConfig();

        String lockKey = PUSH_LOCK_KEY + id;
        if (!redisMutex.tryAcquire(lockKey, Duration.ofSeconds(60))) {
            throw new BusinessException("推送进行中，请勿重复点击");
        }
        try {
            String combined = note.getRawContent() + "\n\n---\n\n" + note.getOrganizedContent();
            // 标签不与正文已有 #标签 重复（照 MemosTagService.pushTagsForNote 口径）
            Set<String> present = MemosTagCodec.collectTagsInContent(combined);
            List<String> toPush = MemosTagCodec.splitTags(note.getTags()).stream()
                    .filter(t -> !present.contains(t)).toList();
            String content = toPush.isEmpty() ? combined
                    : MemosTagCodec.buildContentWithTags(combined, toPush);

            String uid = memosApiClient.createMemo(cfg.baseUrl(), cfg.token(), content);
            note.setStatus(InboxNote.STATUS_PUSHED);
            note.setRemoteUid(uid);
            note.setErrorMsg(null);
            note.setUpdateTime(LocalDateTime.now());
            inboxNoteMapper.updateById(note);
            log.info("[收集箱] 推送成功 id={} uid={} tags={}", id, uid, toPush);
            return toVO(note);
        } catch (Exception e) {
            // 失败保持待审核，记录原因（不落 3：整理本身没失败）
            note.setErrorMsg(truncate("推送失败: " + e.getMessage()));
            note.setUpdateTime(LocalDateTime.now());
            inboxNoteMapper.updateById(note);
            throw e instanceof BusinessException be ? be : new BusinessException("推送失败: " + e.getMessage());
        } finally {
            redisMutex.release(lockKey);
        }
    }

    /** 删除收集箱记录（仅本地，不影响远端已推送的 memo）。 */
    @Transactional
    public void delete(Long id) {
        requireNote(id);
        inboxNoteMapper.deleteById(id);
        log.info("[收集箱] 删除 id={}", id);
    }

    // ===== 私有 helper =====

    private InboxNote requireNote(Long id) {
        InboxNote note = inboxNoteMapper.selectById(id);
        if (note == null) {
            throw new BusinessException("收集箱笔记不存在");
        }
        return note;
    }

    /** 事务提交后再触发异步任务（异步线程独立连接读不到未提交行）。 */
    private void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /** 主线程解析当前操作主体，供异步整理任务透传（token 用量归属真实操作人）。 */
    private String[] resolveSubject() {
        return new String[]{SubjectUtils.subjectType(), SubjectUtils.subjectId()};
    }

    /** 内容类型派生（非落库列）：GITHUB 仓库地址 / URL / TEXT。 */
    public static String deriveContentType(String rawContent) {
        if (!StringUtils.hasText(rawContent)) {
            return "TEXT";
        }
        if (GITHUB_REPO.matcher(rawContent.trim()).matches()) {
            return "GITHUB";
        }
        return URL_PATTERN.matcher(rawContent).find() ? "URL" : "TEXT";
    }

    private InboxNoteVO toVO(InboxNote note) {
        InboxNoteVO vo = new InboxNoteVO();
        vo.setId(note.getId());
        vo.setRawContent(note.getRawContent());
        vo.setContentType(deriveContentType(note.getRawContent()));
        vo.setTitle(note.getTitle());
        vo.setIntent(note.getIntent());
        vo.setTags(List.copyOf(MemosTagCodec.splitTags(note.getTags())));
        vo.setOrganizedContent(note.getOrganizedContent());
        vo.setStatus(note.getStatus());
        vo.setRemoteUid(note.getRemoteUid());
        vo.setModelId(note.getModelId());
        vo.setErrorMsg(note.getErrorMsg());
        vo.setCreateTime(note.getCreateTime());
        vo.setUpdateTime(note.getUpdateTime());
        return vo;
    }

    private static String truncate(String msg) {
        if (msg == null) {
            return null;
        }
        return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
    }
}
