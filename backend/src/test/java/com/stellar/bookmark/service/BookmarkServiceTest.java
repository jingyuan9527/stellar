package com.stellar.bookmark.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.stellar.bookmark.dto.BookmarkBatchDTO;
import com.stellar.bookmark.dto.BookmarkQueryDTO;
import com.stellar.bookmark.entity.Bookmark;
import com.stellar.bookmark.entity.BookmarkCategory;
import com.stellar.bookmark.mapper.BookmarkCategoryMapper;
import com.stellar.bookmark.mapper.BookmarkMapper;
import com.stellar.bookmark.vo.BookmarkCategoryVO;
import com.stellar.bookmark.vo.BookmarkJobResultVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * {@link BookmarkService} 单测：批量操作单条 SQL 收敛、分类计数 DB 聚合、
 * 批量简介/检测任务的状态机与计数。
 */
@ExtendWith(MockitoExtension.class)
class BookmarkServiceTest {

    @Mock
    private BookmarkMapper bookmarkMapper;
    @Mock
    private BookmarkCategoryMapper categoryMapper;
    @Mock
    private BookmarkAiService bookmarkAiService;
    @Mock
    private LinkCheckService linkCheckService;

    private BookmarkService service;

    @BeforeEach
    void setUp() {
        service = new BookmarkService(bookmarkMapper, categoryMapper, bookmarkAiService, linkCheckService);
        // 纯 Mockito 下 lambda 列解析需先注册实体元数据（同 MemosServiceTest 做法）
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Bookmark.class);
    }

    private Bookmark bookmark(long id) {
        Bookmark b = new Bookmark();
        b.setId(id);
        b.setUrl("https://example.com/" + id);
        b.setTitle("站点" + id);
        b.setCreateTime(LocalDateTime.now());
        b.setUpdateTime(LocalDateTime.now());
        return b;
    }

    // ===== 批量操作：单条 SQL 收敛 =====

    @Test
    void batchCategory_单条update替代逐条循环() {
        BookmarkBatchDTO dto = new BookmarkBatchDTO();
        dto.setIds(List.of(1L, 2L, 3L));
        dto.setCategoryId(9L);

        service.batchCategory(dto);

        // 零查询 + 一次 update：字段值全部走 wrapper 下推 DB
        verify(bookmarkMapper, never()).selectBatchIds(any());
        verify(bookmarkMapper, times(1)).update(isNull(), any(Wrapper.class));
        verify(bookmarkMapper, never()).updateById(any(Bookmark.class));
    }

    @Test
    void batchVisibility_单条update替代逐条循环() {
        BookmarkBatchDTO dto = new BookmarkBatchDTO();
        dto.setIds(List.of(1L, 2L));
        dto.setIsPublic(1);

        service.batchVisibility(dto);

        verify(bookmarkMapper, never()).selectBatchIds(any());
        verify(bookmarkMapper, times(1)).update(isNull(), any(Wrapper.class));
    }

    @Test
    void batchSecret_设密藏时强制私有单条update() {
        BookmarkBatchDTO dto = new BookmarkBatchDTO();
        dto.setIds(List.of(1L));
        dto.setIsSecret(1);

        service.batchSecret(dto);

        ArgumentCaptor<Wrapper<Bookmark>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(bookmarkMapper).update(isNull(), captor.capture());
        assertInstanceOf(LambdaUpdateWrapper.class, captor.getValue());
    }

    // ===== 分类计数：GROUP BY 聚合 =====

    @Test
    void listCategories_计数走聚合查询而非全表加载() {
        BookmarkCategory cat = new BookmarkCategory();
        cat.setId(1L);
        cat.setName("开发");
        cat.setSortOrder(1);
        when(categoryMapper.selectList(any())).thenReturn(List.of(cat));

        // DB 聚合返回：categoryId=1 共 3 条（公开 1 条），未分类(NULL) 2 条
        Map<String, Object> row1 = new HashMap<>();
        row1.put("category_id", 1L);
        row1.put("cnt", 3L);
        Map<String, Object> rowPublic = new HashMap<>();
        rowPublic.put("category_id", 1L);
        rowPublic.put("cnt", 1L);
        Map<String, Object> rowNull = new HashMap<>();
        rowNull.put("category_id", null);
        rowNull.put("cnt", 2L);
        when(bookmarkMapper.selectMaps(any())).thenReturn(List.of(row1, rowNull), List.of(rowPublic));

        List<BookmarkCategoryVO> result = service.listCategories();

        assertEquals(1, result.size());
        assertEquals(3L, result.get(0).getCount());
        assertEquals(1L, result.get(0).getPublicCount());
        // 全表实体扫描不应再出现（两次聚合均为 selectMaps）
        verify(bookmarkMapper, never()).selectList(isNull());
    }

    @Test
    void listPublicCategories_只统计公开有效且非密藏的分类() {
        BookmarkCategory cat = new BookmarkCategory();
        cat.setId(1L);
        cat.setName("开发");
        cat.setSortOrder(1);
        when(categoryMapper.selectList(any())).thenReturn(List.of(cat));

        Map<String, Object> row = new HashMap<>();
        row.put("category_id", 1L);
        row.put("cnt", 4L);
        when(bookmarkMapper.selectMaps(any())).thenReturn(List.of(row));

        List<BookmarkCategoryVO> result = service.listPublicCategories();

        assertEquals(1, result.size());
        assertEquals(4L, result.get(0).getPublicCount());
        assertEquals(0L, result.get(0).getCount());
        ArgumentCaptor<Wrapper<Bookmark>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(bookmarkMapper).selectMaps(captor.capture());
        String sql = ((com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Bookmark>) captor.getValue()).getSqlSegment();
        assertTrue(sql.contains("is_public"));
        assertTrue(sql.contains("is_valid"));
        assertTrue(sql.contains("is_secret"));
    }

    @Test
    void pagePublic_支持标题与最早排序参数() {
        Page<Bookmark> page = new Page<>(1, 12);
        page.setRecords(List.of());
        when(bookmarkMapper.selectPage(any(), any())).thenReturn(page);

        BookmarkQueryDTO titleQuery = new BookmarkQueryDTO();
        titleQuery.setSort("title");
        service.pagePublic(titleQuery);
        ArgumentCaptor<Wrapper<Bookmark>> titleCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(bookmarkMapper).selectPage(any(), titleCaptor.capture());
        String titleSql = ((com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Bookmark>) titleCaptor.getValue()).getSqlSegment();
        assertTrue(titleSql.contains("ORDER BY title ASC"), titleSql);

        reset(bookmarkMapper);
        when(bookmarkMapper.selectPage(any(), any())).thenReturn(page);
        BookmarkQueryDTO oldestQuery = new BookmarkQueryDTO();
        oldestQuery.setSort("oldest");
        service.pagePublic(oldestQuery);
        ArgumentCaptor<Wrapper<Bookmark>> oldestCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(bookmarkMapper).selectPage(any(), oldestCaptor.capture());
        String oldestSql = ((com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Bookmark>) oldestCaptor.getValue()).getSqlSegment();
        assertTrue(oldestSql.contains("ORDER BY create_time ASC"), oldestSql);
    }

    // ===== 批量任务：状态机与计数 =====

    @Test
    void batchSummary_成功失败分别计数并落状态() {
        Bookmark ok = bookmark(1);
        Bookmark boom = bookmark(2);
        when(bookmarkMapper.selectBatchIds(List.of(1L, 2L))).thenReturn(List.of(ok, boom));
        when(bookmarkAiService.generateSummary(ok.getUrl())).thenReturn("生成的简介");
        when(bookmarkAiService.generateSummary(boom.getUrl())).thenThrow(new RuntimeException("AI 不可用"));

        BookmarkJobResultVO result = service.batchSummary(List.of(1L, 2L));

        assertEquals(2, result.getProcessed());
        assertEquals(1, result.getSuccess());
        assertEquals(1, result.getFailed());
        assertEquals(2, ok.getSummaryStatus());
        assertEquals("生成的简介", ok.getSummary());
        assertEquals(3, boom.getSummaryStatus());
    }

    @Test
    void batchSummary_空简介按失败处理() {
        Bookmark b = bookmark(1);
        when(bookmarkMapper.selectBatchIds(List.of(1L))).thenReturn(List.of(b));
        when(bookmarkAiService.generateSummary(b.getUrl())).thenReturn(" ");

        BookmarkJobResultVO result = service.batchSummary(List.of(1L));

        assertEquals(0, result.getSuccess());
        assertEquals(1, result.getFailed());
        assertEquals(3, b.getSummaryStatus());
    }

    @Test
    void batchCheck_有效无效分别计数() {
        Bookmark good = bookmark(1);
        Bookmark bad = bookmark(2);
        when(bookmarkMapper.selectBatchIds(List.of(1L, 2L))).thenReturn(List.of(good, bad));
        when(linkCheckService.check(good.getUrl())).thenReturn(true);
        when(linkCheckService.check(bad.getUrl())).thenReturn(false);

        BookmarkJobResultVO result = service.batchCheck(List.of(1L, 2L));

        assertEquals(2, result.getProcessed());
        assertEquals(1, result.getValid());
        assertEquals(1, result.getInvalid());
        assertEquals(2, good.getCheckStatus());
        assertEquals(1, good.getIsValid());
        assertEquals(0, bad.getIsValid());
        assertNotNull(good.getValidCheckedAt());
    }

    // ===== 全量任务入口：仅取 id 投影 =====

    @Test
    void summaryAll_仅投影id列() {
        when(bookmarkMapper.selectList(any(com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper.class)))
                .thenReturn(List.of(bookmark(1)));
        when(bookmarkMapper.selectBatchIds(List.of(1L))).thenReturn(List.of());

        service.summaryAll();

        // 全表入口不再 selectList(null) 加载全部实体
        verify(bookmarkMapper, never()).selectList(isNull());
    }
}
