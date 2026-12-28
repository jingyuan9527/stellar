package com.stellar.bookmark.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.bookmark.dto.BookmarkBatchCreateDTO;
import com.stellar.bookmark.dto.BookmarkBatchDTO;
import com.stellar.bookmark.dto.BookmarkCategoryDTO;
import com.stellar.bookmark.dto.BookmarkCategoryReorderDTO;
import com.stellar.bookmark.dto.BookmarkQueryDTO;
import com.stellar.bookmark.dto.BookmarkSaveDTO;
import com.stellar.bookmark.entity.Bookmark;
import com.stellar.bookmark.entity.BookmarkCategory;
import com.stellar.bookmark.mapper.BookmarkCategoryMapper;
import com.stellar.bookmark.mapper.BookmarkMapper;
import com.stellar.bookmark.vo.BookmarkBatchCreateResultVO;
import com.stellar.bookmark.vo.BookmarkCategoryVO;
import com.stellar.bookmark.vo.BookmarkFetchInfoVO;
import com.stellar.bookmark.vo.BookmarkJobResultVO;
import com.stellar.bookmark.vo.BookmarkVO;
import com.stellar.common.BusinessException;
import com.stellar.infra.SubjectUtils;
import com.stellar.infra.SafeUrlValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 书签编排：站主收藏 CRUD、URL 规范化与查重、新增抓取标题、批量操作、分类管理。
 * <p>AI 简介异步生成在 {@link BookmarkAiService}（独立 bean 保证 {@code @Async} 生效），
 * 走既有 {@code sys_ai_usage} 计费；链接有效性检测在 {@link LinkCheckService}（纯 HTTP，不耗 AI），
 * 新增后自动跑健康检测，状态落库供管理页轮询。
 * <p>关注点拆分：URL 安全校验在 {@link SafeUrlValidator}，出站 HTTP 走 {@link com.stellar.infra.SharedHttpClient}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookmarkService {

    private final BookmarkMapper bookmarkMapper;
    private final BookmarkCategoryMapper categoryMapper;
    private final BookmarkAiService bookmarkAiService;
    private final LinkCheckService linkCheckService;

    /** 抓取标题超时（毫秒） */
    private static final int FETCH_TIMEOUT_MS = 10_000;
    /** 抓取标题响应体上限 2MB */
    private static final int FETCH_MAX_BODY = 2 * 1024 * 1024;

    // ===== 查询 =====

    public Page<BookmarkVO> page(BookmarkQueryDTO query) {
        LambdaQueryWrapper<Bookmark> wrapper = new LambdaQueryWrapper<>();
        // isSecret 过滤：1 仅密藏、0/null 排除密藏（默认列表不含密藏，密藏群才列）
        wrapper.eq(Bookmark::getIsSecret, Integer.valueOf(1).equals(query.getIsSecret()) ? 1 : 0);
        if (StringUtils.hasText(query.getKeyword())) {
            String[] words = query.getKeyword().trim().split("[\\s,，、;；]+");
            wrapper.and(w -> {
                for (String word : words) {
                    if (word.isBlank()) {
                        continue;
                    }
                    w.and(inner -> inner.like(Bookmark::getTitle, word)
                            .or().like(Bookmark::getSummary, word)
                            .or().like(Bookmark::getNote, word)
                            .or().like(Bookmark::getUrl, word));
                }
            });
        }
        if (query.getIsPublic() != null) {
            wrapper.eq(Bookmark::getIsPublic, query.getIsPublic());
        }
        if (query.getIsValid() != null) {
            wrapper.eq(Bookmark::getIsValid, query.getIsValid());
        }
        if (query.getCategoryId() != null) {
            if (query.getCategoryId() == -1L) {
                wrapper.isNull(Bookmark::getCategoryId);
            } else {
                wrapper.eq(Bookmark::getCategoryId, query.getCategoryId());
            }
        }
        wrapper.orderByDesc(Bookmark::getIsPinned)
                .orderByDesc(Bookmark::getCreateTime);
        Page<Bookmark> page = bookmarkMapper.selectPage(
                new Page<>(query.getPageNum(), query.getPageSize()), wrapper);
        Page<BookmarkVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        Map<Long, String> catNames = categoryNameMap();
        voPage.setRecords(page.getRecords().stream().map(b -> toVO(b, catNames)).collect(Collectors.toList()));
        return voPage;
    }

    /** 游客公开页：仅公开且未失效书签（is_valid=0 隐藏，NULL 未检测放行），脱敏（不含 note）；密藏书签无条件排除。 */
    public Page<BookmarkVO> pagePublic(BookmarkQueryDTO query) {
        LambdaQueryWrapper<Bookmark> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Bookmark::getIsPublic, 1).ne(Bookmark::getIsValid, 0).eq(Bookmark::getIsSecret, 0);
        if (StringUtils.hasText(query.getKeyword())) {
            String[] words = query.getKeyword().trim().split("[\\s,，、;；]+");
            wrapper.and(w -> {
                for (String word : words) {
                    if (word.isBlank()) {
                        continue;
                    }
                    w.and(inner -> inner.like(Bookmark::getTitle, word)
                            .or().like(Bookmark::getSummary, word)
                            .or().like(Bookmark::getUrl, word));
                }
            });
        }
        if (query.getCategoryId() != null && query.getCategoryId() != -1L) {
            wrapper.eq(Bookmark::getCategoryId, query.getCategoryId());
        }
        applyPublicSort(wrapper, query.getSort());
        Page<Bookmark> page = bookmarkMapper.selectPage(
                new Page<>(query.getPageNum(), query.getPageSize()), wrapper);
        Page<BookmarkVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        Map<Long, String> catNames = categoryNameMap();
        voPage.setRecords(page.getRecords().stream().map(b -> toPublicVO(b, catNames)).collect(Collectors.toList()));
        return voPage;
    }

    private void applyPublicSort(LambdaQueryWrapper<Bookmark> wrapper, String sort) {
        if ("oldest".equals(sort)) {
            wrapper.orderByAsc(Bookmark::getCreateTime);
        } else if ("title".equals(sort)) {
            wrapper.orderByAsc(Bookmark::getTitle);
        } else {
            wrapper.orderByDesc(Bookmark::getIsPinned).orderByDesc(Bookmark::getCreateTime);
        }
    }

    /**
     * 事务提交后再触发异步后置任务。
     * <p>异步任务在 {@code aiTaskExecutor} 上跑，拿的是独立连接（READ COMMITTED）：
     * 若在本事务提交前就发出，异步线程 {@code selectById} 会读到 null 而静默跳过整批后置处理
     * （标题/健康检测/AI 简介全不执行，状态永久停在"进行中"）。故必须挂 afterCommit。
     */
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

    /** 主线程解析当前操作主体（{type, id}），供异步后置任务透传，保证 token 用量归属真实操作人。 */
    private String[] resolveSubject() {
        return new String[]{SubjectUtils.subjectType(), SubjectUtils.subjectId()};
    }

    // ===== 新增/编辑/删除 =====

    /**
     * 新增书签：URL 规范化 + 业务层查重（已存在抛异常提示）→ 抓取标题 → 落库 →
     * 异步跑「健康检测 + AI 简介」（失败不阻塞，状态可见可手动补跑）；
     * {@code skipAiSummary=true} 时仅执行健康检测，不生成 AI 简介。
     */
    @Transactional
    public BookmarkVO create(BookmarkSaveDTO dto) {
        String url = normalizeUrl(dto.getUrl());
        Bookmark dup = bookmarkMapper.selectOne(new LambdaQueryWrapper<Bookmark>()
                .eq(Bookmark::getUrl, url));
        if (dup != null) {
            throw new BusinessException("该网址已收藏，请勿重复添加");
        }
        Bookmark bookmark = new Bookmark();
        bookmark.setUrl(url);
        bookmark.setTitle(StringUtils.hasText(dto.getTitle()) ? dto.getTitle().trim() : null);
        bookmark.setSummary(dto.getSummary());
        bookmark.setNote(dto.getNote());
        bookmark.setCategoryId(dto.getCategoryId());
        boolean secret = Integer.valueOf(1).equals(dto.getIsSecret());
        bookmark.setIsSecret(secret ? 1 : 0);
        // 密藏强制私有：跨越公开/私有维度
        bookmark.setIsPublic(secret ? 0 : (dto.getIsPublic() == null ? 0 : dto.getIsPublic()));
        bookmark.setIsPinned(dto.getIsPinned() == null ? 0 : dto.getIsPinned());
        boolean skipAiSummary = Boolean.TRUE.equals(dto.getSkipAiSummary());
        bookmark.setSummaryStatus(skipAiSummary ? 0 : 1);
        bookmark.setCheckStatus(1);
        bookmark.setCreateTime(LocalDateTime.now());
        bookmark.setUpdateTime(LocalDateTime.now());
        bookmarkMapper.insert(bookmark);
        log.info("[书签] 新增 id={} url={} title={}", bookmark.getId(), url, bookmark.getTitle());

        // 标题为空则抓取（失败不阻塞保存）
        if (!StringUtils.hasText(bookmark.getTitle())) {
            try {
                bookmark.setTitle(fetchTitle(url));
                bookmarkMapper.updateById(bookmark);
            } catch (Exception e) {
                log.warn("[书签] 新增抓取标题失败 id={} url={}: {}", bookmark.getId(), url, e.getMessage());
            }
        }
        // 异步后置：健康检测 + AI 简介（失败仅状态置失败，不阻塞）；skipAiSummary 时跳过 AI 简介
        // 必须等事务提交后再发，否则异步线程读不到刚插入的行（见 afterCommit 注释）；
        // 主体在主线程解析后透传，保证异步任务的用量归属到真实操作人
        String[] subject = resolveSubject();
        afterCommit(() -> bookmarkAiService.postCreateAsync(bookmark.getId(), url, skipAiSummary,
                subject[0], subject[1]));
        return toVO(bookmark);
    }

    /** 批量新增上限：输入行数超限直接拒绝，护住异步后置的总体耗时与 AI 额度 */
    public static final int BATCH_CREATE_MAX = 50;

    /**
     * 批量新增：一行一 URL，解析→规范化→批次内去重→一次查重→逐条落库，
     * 无效 URL / 已收藏跳过并记入失败明细，标题/健康检测/AI 简介全部挪入异步后置（落库即返回）。
     */
    @Transactional
    public BookmarkBatchCreateResultVO createBatch(BookmarkBatchCreateDTO dto) {
        BookmarkBatchCreateResultVO vo = new BookmarkBatchCreateResultVO();
        List<String> rawLines = parseBatchLines(dto.getUrls());
        if (rawLines.isEmpty()) {
            throw new BusinessException("请输入至少一个网址");
        }
        if (rawLines.size() > BATCH_CREATE_MAX) {
            throw new BusinessException("单批最多新增 " + BATCH_CREATE_MAX + " 条，当前 " + rawLines.size() + " 条");
        }
        // 1) 逐行规范化 + 批次内去重（保留首个出现行，供失败明细回显输入原文）
        Map<String, String> urlByLine = new LinkedHashMap<>();
        for (String line : rawLines) {
            String url;
            try {
                url = normalizeUrl(line);
            } catch (Exception e) {
                addBatchFailed(vo, line, e.getMessage());
                continue;
            }
            urlByLine.putIfAbsent(url, line);
        }
        if (urlByLine.isEmpty()) {
            return vo;
        }
        // 2) DB 查重一次批量查询，命中放在失败明细
        Set<String> existingUrls = bookmarkMapper.selectList(new LambdaQueryWrapper<Bookmark>()
                        .in(Bookmark::getUrl, urlByLine.keySet()))
                .stream().map(Bookmark::getUrl)
                .collect(Collectors.toSet());
        // 3) 逐条落库（标题留空，后置任务异步抓取）
        boolean skipAiSummary = Boolean.TRUE.equals(dto.getSkipAiSummary());
        int isPublic = dto.getIsPublic() == null ? 0 : dto.getIsPublic();
        boolean secret = Integer.valueOf(1).equals(dto.getIsSecret());
        List<Long> insertedIds = new ArrayList<>();
        for (Map.Entry<String, String> entry : urlByLine.entrySet()) {
            String url = entry.getKey();
            if (existingUrls.contains(url)) {
                addBatchFailed(vo, entry.getValue(), "该网址已收藏");
                continue;
            }
            Bookmark bookmark = new Bookmark();
            bookmark.setUrl(url);
            bookmark.setCategoryId(dto.getCategoryId());
            bookmark.setIsSecret(secret ? 1 : 0);
            bookmark.setIsPublic(secret ? 0 : isPublic);
            bookmark.setIsPinned(0);
            bookmark.setSummaryStatus(skipAiSummary ? 0 : 1);
            bookmark.setCheckStatus(1);
            bookmark.setCreateTime(LocalDateTime.now());
            bookmark.setUpdateTime(LocalDateTime.now());
            bookmarkMapper.insert(bookmark);
            insertedIds.add(bookmark.getId());
        }
        vo.setInserted(insertedIds.size());
        log.info("[书签] 批量新增完成 inserted={} failed={} skipAiSummary={}",
                vo.getInserted(), vo.getFailed().size(), skipAiSummary);
        // 4) 异步后置：抓标题 + 健康检测 + AI 简介（单线程串行处理整批）
        // 主体在主线程解析后透传，保证异步任务的用量归属到真实操作人
        if (!insertedIds.isEmpty()) {
            String[] subject = resolveSubject();
            afterCommit(() -> bookmarkAiService.postCreateBatchAsync(insertedIds, skipAiSummary,
                    subject[0], subject[1]));
        }
        return vo;
    }

    /** 单次 HTML 导入上限：护住异步后置总体耗时与 AI 额度。 */
    public static final int IMPORT_MAX = 1000;

    /**
     * 浏览器书签 HTML（Netscape Bookmark File Format）导入：解析 → 规范化 → 批次内去重 →
     * DB 查重 → 逐条落库（带标题/分类）→ 异步后置标题/健康检测/AI 简介；返回汇总。
     * <p>createCategories=true 时把 HTML 文件夹映射为书签分类（已存在则复用）。
     */
    @Transactional
    public BookmarkBatchCreateResultVO importHtml(String html, boolean createCategories) {
        List<BookmarkHtmlImporter.Parsed> parsed = BookmarkHtmlImporter.parse(html);
        if (parsed.isEmpty()) {
            throw new BusinessException("未解析到任何书签");
        }
        if (parsed.size() > IMPORT_MAX) {
            throw new BusinessException("单次最多导入 " + IMPORT_MAX + " 条，当前 " + parsed.size() + " 条");
        }
        // 文件夹 → 分类 ID 映射（已在事务内，顺序建/查一致）
        Map<String, Long> folderCat = new LinkedHashMap<>();
        if (createCategories) {
            for (BookmarkHtmlImporter.Parsed p : parsed) {
                if (p.folder != null && !p.folder.isEmpty() && !folderCat.containsKey(p.folder)) {
                    folderCat.put(p.folder, resolveCategory(p.folder));
                }
            }
        }
        // 规范化 + 批次内去重（保留首个出现）
        Map<String, BookmarkHtmlImporter.Parsed> byUrl = new LinkedHashMap<>();
        BookmarkBatchCreateResultVO vo = new BookmarkBatchCreateResultVO();
        for (BookmarkHtmlImporter.Parsed p : parsed) {
            String url;
            try {
                url = normalizeUrl(p.url);
            } catch (Exception e) {
                addBatchFailed(vo, p.url, e.getMessage());
                continue;
            }
            byUrl.putIfAbsent(url, p);
        }
        if (byUrl.isEmpty()) {
            return vo;
        }
        // DB 查重一次
        Set<String> existing = bookmarkMapper.selectList(new LambdaQueryWrapper<Bookmark>()
                        .in(Bookmark::getUrl, byUrl.keySet()))
                .stream().map(Bookmark::getUrl).collect(Collectors.toSet());
        List<Long> insertedIds = new ArrayList<>();
        for (Map.Entry<String, BookmarkHtmlImporter.Parsed> entry : byUrl.entrySet()) {
            String url = entry.getKey();
            if (existing.contains(url)) {
                addBatchFailed(vo, url, "该网址已收藏");
                continue;
            }
            BookmarkHtmlImporter.Parsed p = entry.getValue();
            Bookmark bookmark = new Bookmark();
            bookmark.setUrl(url);
            bookmark.setTitle(StringUtils.hasText(p.title) ? p.title.trim() : null);
            bookmark.setNote(StringUtils.hasText(p.tags) ? "标签: " + p.tags : null);
            if (createCategories && p.folder != null) {
                bookmark.setCategoryId(folderCat.get(p.folder));
            }
            bookmark.setIsSecret(0);
            bookmark.setIsPublic(0);
            bookmark.setIsPinned(0);
            bookmark.setSummaryStatus(1);
            bookmark.setCheckStatus(1);
            bookmark.setCreateTime(LocalDateTime.now());
            bookmark.setUpdateTime(LocalDateTime.now());
            bookmarkMapper.insert(bookmark);
            insertedIds.add(bookmark.getId());
        }
        vo.setInserted(insertedIds.size());
        log.info("[书签] HTML 导入完成 inserted={} failed={} createCategories={}",
                vo.getInserted(), vo.getFailed().size(), createCategories);
        // 异步后置：抓标题 + 健康检测 + AI 简介
        if (!insertedIds.isEmpty()) {
            String[] subject = resolveSubject();
            afterCommit(() -> bookmarkAiService.postCreateBatchAsync(insertedIds, false,
                    subject[0], subject[1]));
        }
        return vo;
    }

    /** 按文件夹名解析分类：已存在则复用，否则新建。 */
    private Long resolveCategory(String name) {
        BookmarkCategory existing = categoryMapper.selectOne(new LambdaQueryWrapper<BookmarkCategory>()
                .eq(BookmarkCategory::getName, name));
        if (existing != null) {
            return existing.getId();
        }
        BookmarkCategoryDTO dto = new BookmarkCategoryDTO();
        dto.setName(name);
        return createCategory(dto).getId();
    }

    /** 解析批量输入：按行拆分、去空白，跳过空行与 # 注释行。 */
    private List<String> parseBatchLines(String urls) {
        List<String> result = new ArrayList<>();
        for (String line : urls.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            result.add(trimmed);
        }
        return result;
    }

    /** 追加一条失败明细。 */
    private void addBatchFailed(BookmarkBatchCreateResultVO vo, String line, String reason) {
        BookmarkBatchCreateResultVO.FailedItem item = new BookmarkBatchCreateResultVO.FailedItem();
        item.setLine(line);
        item.setReason(reason);
        vo.getFailed().add(item);
        log.debug("[书签] 批量新增失败明细 line={} reason={}", line, reason);
    }

    /** 编辑书签：仅更新可编辑字段，URL 变更时重新查重并异步复检、清空简介状态。 */
    @Transactional
    public BookmarkVO update(BookmarkSaveDTO dto) {
        Bookmark bookmark = bookmarkMapper.selectById(dto.getId());
        if (bookmark == null) {
            throw new BusinessException("书签不存在");
        }
        String url = normalizeUrl(dto.getUrl());
        if (!url.equals(bookmark.getUrl())) {
            Bookmark dup = bookmarkMapper.selectOne(new LambdaQueryWrapper<Bookmark>()
                    .eq(Bookmark::getUrl, url).ne(Bookmark::getId, dto.getId()));
            if (dup != null) {
                throw new BusinessException("该网址已收藏，请勿重复添加");
            }
        }
        boolean urlChanged = !url.equals(bookmark.getUrl());
        bookmark.setUrl(url);
        bookmark.setTitle(dto.getTitle());
        bookmark.setSummary(dto.getSummary());
        bookmark.setNote(dto.getNote());
        bookmark.setCategoryId(dto.getCategoryId());
        boolean secret = Integer.valueOf(1).equals(dto.getIsSecret());
        bookmark.setIsSecret(secret ? 1 : 0);
        // 密藏强制私有；非密藏时按传入 isPublic（默认私有）
        bookmark.setIsPublic(secret ? 0 : (dto.getIsPublic() == null ? 0 : dto.getIsPublic()));
        bookmark.setIsPinned(dto.getIsPinned() == null ? 0 : dto.getIsPinned());
        bookmark.setSummaryStatus(StringUtils.hasText(dto.getSummary()) ? 2 : 0);
        if (urlChanged) {
            bookmark.setCheckStatus(1);
        }
        bookmark.setUpdateTime(LocalDateTime.now());
        bookmarkMapper.updateById(bookmark);
        log.info("[书签] 编辑 id={} url={} urlChanged={}", bookmark.getId(), url, urlChanged);
        // URL 变更后异步复检链接有效性（编辑保存不阻塞）
        if (urlChanged) {
            afterCommit(() -> bookmarkAiService.checkStatusAsync(bookmark.getId(), url));
        }
        return toVO(bookmark);
    }

    /** 单删。 */
    @Transactional
    public void delete(Long id) {
        bookmarkMapper.deleteById(id);
        log.info("[书签] 删除 id={}", id);
    }

    /** 批量删除。 */
    @Transactional
    public void deleteBatch(List<Long> ids) {
        bookmarkMapper.deleteBatchIds(ids);
        log.info("[书签] 批量删除 count={}", ids.size());
    }

    // ===== 批量操作 =====

    /** 批量改分类。 */
    @Transactional
    public void batchCategory(BookmarkBatchDTO dto) {
        bookmarkMapper.update(null, new LambdaUpdateWrapper<Bookmark>()
                .in(Bookmark::getId, dto.getIds())
                .set(Bookmark::getCategoryId, dto.getCategoryId())
                .set(Bookmark::getUpdateTime, LocalDateTime.now()));
        log.info("[书签] 批量改分类 count={} categoryId={}", dto.getIds().size(), dto.getCategoryId());
    }

    /** 批量切公开/私有。 */
    @Transactional
    public void batchVisibility(BookmarkBatchDTO dto) {
        bookmarkMapper.update(null, new LambdaUpdateWrapper<Bookmark>()
                .in(Bookmark::getId, dto.getIds())
                .set(Bookmark::getIsPublic, dto.getIsPublic())
                .set(Bookmark::getUpdateTime, LocalDateTime.now()));
        log.info("[书签] 批量切公开 count={} isPublic={}", dto.getIds().size(), dto.getIsPublic());
    }

    /** 批量设密藏/移出密藏：设密藏强制私有；移出密藏回私有（不自动公开）。 */
    @Transactional
    public void batchSecret(BookmarkBatchDTO dto) {
        boolean secret = Integer.valueOf(1).equals(dto.getIsSecret());
        bookmarkMapper.update(null, new LambdaUpdateWrapper<Bookmark>()
                .in(Bookmark::getId, dto.getIds())
                .set(Bookmark::getIsSecret, secret ? 1 : 0)
                // 设密藏强制私有；移出密藏回私有，避免误公开
                .set(Bookmark::getIsPublic, 0)
                .set(Bookmark::getUpdateTime, LocalDateTime.now()));
        log.info("[书签] 批量设密藏 count={} isSecret={}", dto.getIds().size(), dto.getIsSecret());
    }

    /** 批量刷新 AI 简介（串行，逐条 try/catch 汇总，逐条更新生成状态供前端轮询）。 */
    public BookmarkJobResultVO batchSummary(List<Long> ids) {
        BookmarkJobResultVO result = new BookmarkJobResultVO();
        List<Bookmark> list = bookmarkMapper.selectBatchIds(ids);
        result.setProcessed(list.size());
        for (Bookmark b : list) {
            b.setSummaryStatus(1);
            b.setUpdateTime(LocalDateTime.now());
            bookmarkMapper.updateById(b);
            try {
                String summary = bookmarkAiService.generateSummary(b.getUrl());
                if (!StringUtils.hasText(summary)) {
                    b.setSummaryStatus(3);
                    b.setUpdateTime(LocalDateTime.now());
                    bookmarkMapper.updateById(b);
                    result.setFailed(result.getFailed() + 1);
                    continue;
                }
                b.setSummary(summary);
                b.setSummaryStatus(2);
                b.setUpdateTime(LocalDateTime.now());
                bookmarkMapper.updateById(b);
                result.setSuccess(result.getSuccess() + 1);
            } catch (Exception e) {
                b.setSummaryStatus(3);
                b.setUpdateTime(LocalDateTime.now());
                bookmarkMapper.updateById(b);
                result.setFailed(result.getFailed() + 1);
                log.error("[书签] 批量刷新简介失败 id={} url={}: {}", b.getId(), b.getUrl(), e.getMessage(), e);
            }
        }
        log.info("[书签] 批量刷新简介完成 processed={} success={} failed={}",
                result.getProcessed(), result.getSuccess(), result.getFailed());
        return result;
    }

    /** 批量检测链接（串行，逐条 try/catch 汇总，逐条更新检测状态供前端轮询）。 */
    public BookmarkJobResultVO batchCheck(List<Long> ids) {
        BookmarkJobResultVO result = new BookmarkJobResultVO();
        List<Bookmark> list = bookmarkMapper.selectBatchIds(ids);
        result.setProcessed(list.size());
        for (Bookmark b : list) {
            b.setCheckStatus(1);
            b.setUpdateTime(LocalDateTime.now());
            bookmarkMapper.updateById(b);
            try {
                boolean valid = linkCheckService.check(b.getUrl());
                b.setIsValid(valid ? 1 : 0);
                b.setCheckStatus(2);
                b.setValidCheckedAt(LocalDateTime.now());
                b.setUpdateTime(LocalDateTime.now());
                bookmarkMapper.updateById(b);
                result.setSuccess(result.getSuccess() + 1);
                if (valid) {
                    result.setValid(result.getValid() + 1);
                } else {
                    result.setInvalid(result.getInvalid() + 1);
                }
            } catch (Exception e) {
                // 未拿到结论：回退为"未检测"，避免停留在检测中导致前端无限轮询
                b.setCheckStatus(0);
                b.setUpdateTime(LocalDateTime.now());
                bookmarkMapper.updateById(b);
                result.setFailed(result.getFailed() + 1);
                log.error("[书签] 批量检测链接失败 id={} url={}: {}", b.getId(), b.getUrl(), e.getMessage(), e);
            }
        }
        log.info("[书签] 批量检测链接完成 processed={} valid={} invalid={} failed={}",
                result.getProcessed(), result.getValid(), result.getInvalid(), result.getFailed());
        return result;
    }

    /** 全局一键刷新全部简介（含无简介与已有简介，全部重刷）。 */
    public BookmarkJobResultVO summaryAll() {
        List<Long> ids = bookmarkMapper.selectList(new LambdaQueryWrapper<Bookmark>().select(Bookmark::getId))
                .stream().map(Bookmark::getId).collect(Collectors.toList());
        return batchSummary(ids);
    }

    /** 全局一键检测所有链接。 */
    public BookmarkJobResultVO checkAll() {
        List<Long> ids = bookmarkMapper.selectList(new LambdaQueryWrapper<Bookmark>().select(Bookmark::getId))
                .stream().map(Bookmark::getId).collect(Collectors.toList());
        return batchCheck(ids);
    }

    // ===== 新增弹窗 URL 即时抓取预览 =====

    /** 输入 URL 即时抓取标题 + 查重（不落库）。 */
    public BookmarkFetchInfoVO fetchInfo(String rawUrl) {
        String url = normalizeUrl(rawUrl);
        BookmarkFetchInfoVO vo = new BookmarkFetchInfoVO();
        vo.setUrl(url);
        vo.setExists(bookmarkMapper.selectCount(new LambdaQueryWrapper<Bookmark>()
                .eq(Bookmark::getUrl, url)) > 0);
        try {
            vo.setTitle(fetchTitle(url));
        } catch (Exception e) {
            log.warn("[书签] 抓取标题失败 url={}: {}", url, e.getMessage());
        }
        return vo;
    }

    // ===== 分类管理 =====

    public List<BookmarkCategoryVO> listCategories() {
        List<BookmarkCategory> categories = categoryMapper.selectList(
                new LambdaQueryWrapper<BookmarkCategory>().orderByAsc(BookmarkCategory::getSortOrder));
        // 分类计数下推 DB 聚合（GROUP BY），避免全表实体加载进内存
        Map<Long, Long> countMap = countByCategory(null);
        Map<Long, Long> publicCountMap = countByCategory(1);
        return categories.stream().map(c -> {
            BookmarkCategoryVO vo = new BookmarkCategoryVO();
            vo.setId(c.getId());
            vo.setName(c.getName());
            vo.setSortOrder(c.getSortOrder());
            vo.setCount(countMap.getOrDefault(c.getId(), 0L));
            vo.setPublicCount(publicCountMap.getOrDefault(c.getId(), 0L));
            return vo;
        }).collect(Collectors.toList());
    }

    /** 公开页分类角标：口径与 pagePublic 一致，失效与密藏书签不参与计数。 */
    public List<BookmarkCategoryVO> listPublicCategories() {
        List<BookmarkCategory> categories = categoryMapper.selectList(
                new LambdaQueryWrapper<BookmarkCategory>().orderByAsc(BookmarkCategory::getSortOrder));
        Map<Long, Long> publicCountMap = countPublicValidByCategory();
        return categories.stream().map(c -> {
            BookmarkCategoryVO vo = new BookmarkCategoryVO();
            vo.setId(c.getId());
            vo.setName(c.getName());
            vo.setSortOrder(c.getSortOrder());
            vo.setPublicCount(publicCountMap.getOrDefault(c.getId(), 0L));
            return vo;
        }).collect(Collectors.toList());
    }

    private Map<Long, Long> countPublicValidByCategory() {
        QueryWrapper<Bookmark> wrapper = new QueryWrapper<Bookmark>()
                .select("category_id", "COUNT(*) AS cnt")
                .eq("is_public", 1)
                .ne("is_valid", 0)
                .eq("is_secret", 0)
                .groupBy("category_id");
        Map<Long, Long> result = new HashMap<>();
        for (Map<String, Object> row : bookmarkMapper.selectMaps(wrapper)) {
            Object cid = row.containsKey("categoryId") ? row.get("categoryId") : row.get("category_id");
            Object cnt = row.get("cnt");
            long categoryId = cid == null ? -1L : ((Number) cid).longValue();
            result.merge(categoryId, cnt == null ? 0L : ((Number) cnt).longValue(), Long::sum);
        }
        return result;
    }

    /**
     * 按分类聚合计数（category_id 为 NULL 归入 -1L=未分类）。
     * selectMaps 键大小写/下划线取决于驱动元数据，此处双读兼容 categoryId 与 category_id。
     */
    private Map<Long, Long> countByCategory(Integer isPublic) {
        QueryWrapper<Bookmark> wrapper = new QueryWrapper<Bookmark>()
                .select("category_id", "COUNT(*) AS cnt")
                .groupBy("category_id");
        if (isPublic != null) {
            wrapper.eq("is_public", isPublic);
        }
        Map<Long, Long> result = new HashMap<>();
        for (Map<String, Object> row : bookmarkMapper.selectMaps(wrapper)) {
            Object cid = row.containsKey("categoryId") ? row.get("categoryId") : row.get("category_id");
            Object cnt = row.get("cnt");
            long categoryId = cid == null ? -1L : ((Number) cid).longValue();
            result.merge(categoryId, cnt == null ? 0L : ((Number) cnt).longValue(), Long::sum);
        }
        return result;
    }

    @Transactional
    public BookmarkCategoryVO createCategory(BookmarkCategoryDTO dto) {
        BookmarkCategory category = new BookmarkCategory();
        category.setName(dto.getName().trim());
        category.setSortOrder(categoryMapper.selectCount(null).intValue());
        category.setCreateTime(LocalDateTime.now());
        category.setUpdateTime(LocalDateTime.now());
        categoryMapper.insert(category);
        log.info("[书签] 新增分类 id={} name={}", category.getId(), category.getName());
        BookmarkCategoryVO vo = new BookmarkCategoryVO();
        vo.setId(category.getId());
        vo.setName(category.getName());
        vo.setSortOrder(category.getSortOrder());
        return vo;
    }

    @Transactional
    public void updateCategory(BookmarkCategoryDTO dto) {
        BookmarkCategory category = categoryMapper.selectById(dto.getId());
        if (category == null) {
            throw new BusinessException("分类不存在");
        }
        category.setName(dto.getName().trim());
        category.setUpdateTime(LocalDateTime.now());
        categoryMapper.updateById(category);
        log.info("[书签] 编辑分类 id={} name={}", category.getId(), category.getName());
    }

    /** 删除分类：书签自动归入未分类（category_id=null）。 */
    @Transactional
    public void deleteCategory(Long id) {
        List<Bookmark> list = bookmarkMapper.selectList(new LambdaQueryWrapper<Bookmark>()
                .eq(Bookmark::getCategoryId, id));
        for (Bookmark b : list) {
            b.setCategoryId(null);
            b.setUpdateTime(LocalDateTime.now());
            bookmarkMapper.updateById(b);
        }
        categoryMapper.deleteById(id);
        log.info("[书签] 删除分类 id={} 迁移书签 count={}", id, list.size());
    }

    /** 分类拖拽排序：按传入顺序重写 sort_order。 */
    @Transactional
    public void reorderCategories(BookmarkCategoryReorderDTO dto) {
        List<BookmarkCategory> all = categoryMapper.selectList(null);
        Map<Long, BookmarkCategory> byId = all.stream()
                .collect(Collectors.toMap(BookmarkCategory::getId, Function.identity()));
        int order = 0;
        for (Long id : dto.getIds()) {
            BookmarkCategory c = byId.get(id);
            if (c != null) {
                c.setSortOrder(order++);
                c.setUpdateTime(LocalDateTime.now());
                categoryMapper.updateById(c);
            }
        }
        log.info("[书签] 分类拖拽排序 count={}", dto.getIds().size());
    }

    // ===== 私有 helper =====

    /** URL 规范化：无 scheme 补 https://，去尾部斜杠，安全校验。 */
    private String normalizeUrl(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            throw new BusinessException("网址不能为空");
        }
        String trimmed = rawUrl.trim();
        if (!trimmed.matches("(?i)^https?://.*")) {
            trimmed = "https://" + trimmed;
        }
        URI uri = SafeUrlValidator.validatePublicHttpUrl(trimmed, "书签网址");
        String normalized = uri.toString();
        // 去尾部斜杠（保留根路径 "/"）
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /** 抓取网页标题（jsoup，走 SafeUrlValidator 防 SSRF，失败抛异常由调用方处理）。 */
    private String fetchTitle(String url) throws Exception {
        URI uri = SafeUrlValidator.validatePublicHttpUrl(url, "书签抓取");
        Document doc = Jsoup.connect(uri.toString())
                .followRedirects(false)
                .timeout(FETCH_TIMEOUT_MS)
                .maxBodySize(FETCH_MAX_BODY)
                .userAgent("Mozilla/5.0 (compatible; StellarBot/1.0; +https://booksy.cf)")
                .execute()
                .parse();
        String title = doc.title() == null ? "" : doc.title().trim();
        return title.isEmpty() ? null : title;
    }

    private BookmarkVO toVO(Bookmark b) {
        return toVO(b, categoryNameMap());
    }

    private BookmarkVO toVO(Bookmark b, Map<Long, String> catNames) {
        BookmarkVO vo = new BookmarkVO();
        vo.setId(b.getId());
        vo.setUrl(b.getUrl());
        vo.setTitle(b.getTitle());
        vo.setSummary(b.getSummary());
        vo.setNote(b.getNote());
        vo.setCategoryId(b.getCategoryId());
        vo.setCategoryName(b.getCategoryId() == null ? null : catNames.get(b.getCategoryId()));
        vo.setIsPublic(b.getIsPublic());
        vo.setIsSecret(b.getIsSecret());
        vo.setIsValid(b.getIsValid());
        vo.setIsPinned(b.getIsPinned());
        vo.setValidCheckedAt(b.getValidCheckedAt());
        vo.setSummaryStatus(b.getSummaryStatus());
        vo.setCheckStatus(b.getCheckStatus());
        vo.setCreateTime(b.getCreateTime());
        vo.setUpdateTime(b.getUpdateTime());
        return vo;
    }

    private BookmarkVO toPublicVO(Bookmark b) {
        return toPublicVO(b, categoryNameMap());
    }

    /** 公开页 VO：脱敏，不含 note。 */
    private BookmarkVO toPublicVO(Bookmark b, Map<Long, String> catNames) {
        BookmarkVO vo = toVO(b, catNames);
        vo.setNote(null);
        return vo;
    }

    /** 分类 ID→名称 映射（分页一次取齐，避免 N+1）。 */
    private Map<Long, String> categoryNameMap() {
        return categoryMapper.selectList(null).stream()
                .collect(Collectors.toMap(BookmarkCategory::getId, BookmarkCategory::getName, (a, b) -> a));
    }
}
