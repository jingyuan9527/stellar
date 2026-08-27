package com.stellar.system.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.common.BusinessException;
import com.stellar.common.FileConstants;
import com.stellar.system.dto.SysFileQueryDTO;
import com.stellar.system.entity.SysFile;
import com.stellar.system.entity.SysUser;
import com.stellar.system.mapper.SysFileMapper;
import com.stellar.system.mapper.SysUserMapper;
import com.stellar.system.vo.SysFileDeleteVO;
import com.stellar.system.vo.SysFileVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 文件服务：上传、分页（联查上传者用户名）、删除（引用校验+可强制）。
 * <p>上传记录登录者 user_id 与来源 source；分页不加载 data 二进制（@TableField(select=false)）；
 * 删除前经 FileReferenceProvider SPI 汇总各业务模块引用，被引用时阻断，force=true 才硬删。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileService {

    private final SysFileMapper fileMapper;
    private final SysUserMapper sysUserMapper;
    /** 各业务模块注册的文件引用提供者（头像/海螺/AI产物/商品内容等） */
    private final List<FileReferenceProvider> referenceProviders;

    /** 来源标注最大长度（与 sys_file.source 列宽一致） */
    private static final int SOURCE_MAX_LEN = 32;

    /**
     * 仪表盘文件统计专用：仅取 ext/size/createTime 三列（不含 data 二进制与全字段），
     * 供 dashboard 模块经 service 层取数，避免跨模块直插 system 的 mapper。
     */
    public List<SysFile> listStatFields() {
        return fileMapper.selectList(new LambdaQueryWrapper<SysFile>()
                .select(SysFile::getExt, SysFile::getSize, SysFile::getCreateTime));
    }

    /**
     * 上传文件（图片/音频），二进制存库，返回相对 URL 如 /file/123。
     *
     * @param isPublic 游客可见（头像/海螺预设等落地页素材传 true；默认私有仅本人可读）
     * @param source   来源用途标注（profile-avatar/conch-audio/shop-content 等，供文件管理与删删引用提示）
     */
    public String upload(MultipartFile file, boolean isPublic, String source) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("上传文件为空");
        }
        String original = file.getOriginalFilename();
        String ext = "";
        if (original != null && original.contains(".")) {
            ext = original.substring(original.lastIndexOf('.') + 1).toLowerCase();
        }
        if (!FileConstants.ALLOWED_EXT.contains(ext)) {
            throw new BusinessException("不支持的文件类型，仅允许图片或音频");
        }
        SysFile entity = new SysFile();
        entity.setOriginalName(original);
        entity.setExt(ext);
        // contentType 由扩展名白名单映射得出，不采信客户端声明（防 text/html 借同源回显实现存储型 XSS）
        entity.setContentType(FileConstants.CONTENT_TYPE_BY_EXT.get(ext));
        entity.setSize(file.getSize());
        try {
            entity.setData(file.getBytes());
        } catch (IOException e) {
            log.error("[文件上传] 读取字节失败 orig={} err={}", original, e.getMessage(), e);
            throw new BusinessException("文件读取失败");
        }
        entity.setUserId(StpUtil.getLoginIdAsLong());
        entity.setIsPublic(isPublic);
        entity.setSource(source != null && source.length() > SOURCE_MAX_LEN
                ? source.substring(0, SOURCE_MAX_LEN) : source);
        entity.setCreateTime(LocalDateTime.now());
        fileMapper.insert(entity);
        String url = "/file/" + entity.getId();
        log.info("[文件上传] 成功 orig={} size={} user={} public={} source={} -> {}",
                original, file.getSize(), entity.getUserId(), isPublic, source, url);
        return url;
    }

    /**
     * 按主键查全字段（含 data，供二进制读取）。
     */
    public SysFile getFull(Long id) {
        return fileMapper.selectFullById(id);
    }

    /**
     * 跨模块落文件入口：调用方自建实体（含二进制）直接入库，返回后 id 已回填。
     */
    public SysFile create(SysFile file) {
        fileMapper.insert(file);
        return file;
    }

    /**
     * 文件是否存在（供引用方挂载前校验）。
     */
    public boolean exists(Long id) {
        return id != null && fileMapper.selectById(id) != null;
    }

    /**
     * 静默硬删除（引用方清理产物用）：不存在时不动、不报错，区别于 remove 的强校验语义。
     */
    public void deleteById(Long id) {
        if (id == null || fileMapper.selectById(id) == null) {
            return;
        }
        fileMapper.deleteById(id);
    }

    /**
     * 分页查询（不含 data），联查上传者用户名。
     */
    public Page<SysFileVO> page(SysFileQueryDTO query) {
        Page<SysFile> page = new Page<>(query.getPageNum(), query.getPageSize());
        String fileType = query.getFileType();
        LambdaQueryWrapper<SysFile> wrapper = new LambdaQueryWrapper<SysFile>()
                .like(StringUtils.hasText(query.getOriginalName()),
                        SysFile::getOriginalName, query.getOriginalName())
                .eq(query.getUserId() != null, SysFile::getUserId, query.getUserId())
                .ge(query.getStartTime() != null, SysFile::getCreateTime, query.getStartTime())
                .le(query.getEndTime() != null, SysFile::getCreateTime, query.getEndTime())
                .in("image".equals(fileType), SysFile::getExt, FileConstants.IMAGE_EXT)
                .in("audio".equals(fileType), SysFile::getExt, FileConstants.AUDIO_EXT)
                .orderByDesc(SysFile::getCreateTime);
        Page<SysFile> result = fileMapper.selectPage(page, wrapper);

        Set<Long> userIds = result.getRecords().stream()
                .map(SysFile::getUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> nameMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            List<SysUser> users = sysUserMapper.selectBatchIds(userIds);
            for (SysUser u : users) {
                nameMap.put(u.getId(), u.getUsername());
            }
        }

        Page<SysFileVO> voPage = new Page<>();
        voPage.setTotal(result.getTotal());
        voPage.setSize(result.getSize());
        voPage.setCurrent(result.getCurrent());
        voPage.setPages(result.getPages());
        voPage.setRecords(result.getRecords().stream().map(f -> {
            SysFileVO vo = new SysFileVO();
            vo.setId(f.getId());
            vo.setOriginalName(f.getOriginalName());
            vo.setExt(f.getExt());
            vo.setContentType(f.getContentType());
            vo.setSize(f.getSize());
            vo.setUserId(f.getUserId());
            vo.setUploaderName(f.getUserId() != null ? nameMap.get(f.getUserId()) : null);
            vo.setIsPublic(Boolean.TRUE.equals(f.getIsPublic()));
            vo.setSource(f.getSource());
            vo.setCreateTime(f.getCreateTime());
            return vo;
        }).collect(Collectors.toList()));
        return voPage;
    }

    /**
     * 删除单条（引用校验）：被引用且未强制时返回引用明细不删除，供前端二次确认。
     */
    public SysFileDeleteVO remove(Long id, boolean force) {
        SysFile file = fileMapper.selectById(id);
        if (file == null) {
            throw new BusinessException("文件不存在");
        }
        List<String> refs = findReferences(List.of(id));
        if (!refs.isEmpty() && !force) {
            log.info("[文件管理] 删除阻断 id={} orig={} 引用={}", id, file.getOriginalName(), refs);
            return blocked(refs);
        }
        fileMapper.deleteById(id);
        log.info("[文件管理] 删除 id={} orig={} size={} force={} 引用={}",
                id, file.getOriginalName(), file.getSize(), force, refs);
        return deleted();
    }

    /**
     * 批量删除（引用校验）：任一文件被引用即整体阻断（避免半删状态），返回全部明细。
     */
    public SysFileDeleteVO removeBatch(List<Long> ids, boolean force) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("未选择要删除的文件");
        }
        List<SysFile> files = fileMapper.selectBatchIds(ids);
        if (files.size() != ids.size()) {
            throw new BusinessException("部分文件不存在，请刷新后重试");
        }
        List<String> refs = findReferences(ids);
        if (!refs.isEmpty() && !force) {
            log.info("[文件管理] 批量删除阻断 ids={} 引用={}", ids, refs);
            return blocked(refs);
        }
        fileMapper.deleteBatchIds(ids);
        String names = files.stream()
                .map(f -> f.getId() + ":" + f.getOriginalName())
                .collect(Collectors.joining(","));
        log.info("[文件管理] 批量删除 count={} ids={} names={} force={} 引用={}", ids.size(), ids, names, force, refs);
        return deleted();
    }

    /** 汇总各业务模块的引用描述 */
    private List<String> findReferences(List<Long> ids) {
        Set<Long> idSet = Set.copyOf(ids);
        return referenceProviders.stream()
                .map(p -> p.findReferences(idSet))
                .flatMap(List::stream)
                .toList();
    }

    private SysFileDeleteVO blocked(List<String> refs) {
        SysFileDeleteVO vo = new SysFileDeleteVO();
        vo.setDeleted(false);
        vo.setReferences(refs);
        return vo;
    }

    private SysFileDeleteVO deleted() {
        SysFileDeleteVO vo = new SysFileDeleteVO();
        vo.setDeleted(true);
        vo.setReferences(List.of());
        return vo;
    }
}
