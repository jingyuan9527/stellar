package com.stellar.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.annotation.Log;
import com.stellar.common.BusinessException;
import com.stellar.common.FileConstants;
import com.stellar.common.Result;
import com.stellar.common.ResultCode;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.common.annotation.PublicAccess;
import com.stellar.system.dto.SysFileBatchDeleteDTO;
import com.stellar.system.dto.SysFileQueryDTO;
import com.stellar.system.entity.SysFile;
import com.stellar.enums.OperationType;
import com.stellar.system.service.FileService;
import com.stellar.system.vo.SysFileDeleteVO;
import com.stellar.system.vo.SysFileVO;
import cn.dev33.satoken.stp.StpUtil;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Objects;

/**
 * 文件管理：上传需登录（默认私有）；GET /file/{id} 免登录但仅 is_public 文件游客可读，
 * 私有文件仅上传者本人可读（防匿名枚举 id 下载）。列表/删除需登录。二进制存库 sys_file。
 */
@Slf4j
@RestController
@RequestMapping("/file")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @PostMapping("/upload")
    @Log(title = "文件上传", type = OperationType.OTHER)
    public Result<String> upload(@RequestParam("file") MultipartFile file,
                                 @RequestParam(value = "isPublic", required = false, defaultValue = "false")
                                 boolean isPublic,
                                 @RequestParam(value = "source", required = false, defaultValue = "")
                                 String source) {
        return Result.success(fileService.upload(file, isPublic, source));
    }

    /**
     * 按 ID 获取文件二进制。公开文件（头像/海螺预设等）游客可读且可长缓存；
     * 私有文件仅上传者本人可读，防 IDOR 枚举下载。
     * <p>命中 @PublicAccess 跳过登录校验，可见性在方法内校验。
     */
    @PublicAccess
    @GetMapping("/{id}")
    public ResponseEntity<byte[]> get(@PathVariable Long id) {
        SysFile entity = fileService.getFull(id);
        if (entity == null || entity.getData() == null) {
            throw new BusinessException("文件不存在");
        }
        boolean publicReadable = Boolean.TRUE.equals(entity.getIsPublic());
        if (!publicReadable
                && (!StpUtil.isLogin()
                    || !Objects.equals(StpUtil.getLoginIdAsLong(), entity.getUserId()))) {
            log.warn("[文件下载] 越权尝试 id={} requester={} owner={}",
                    id, StpUtil.getLoginIdDefaultNull(), entity.getUserId());
            throw new BusinessException(ResultCode.FORBIDDEN);
        }
        // contentType 按扩展名白名单映射，不回显库中历史值（历史行可能存有客户端伪造的 text/html）；
        // getOrDefault 对 null key 会抛 NPE，需先判空——历史行 ext 可能为空
        String ext = entity.getExt();
        String contentType = (ext == null)
                ? "application/octet-stream"
                : FileConstants.CONTENT_TYPE_BY_EXT.getOrDefault(ext, "application/octet-stream");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(entity.getData().length))
                // sandbox 禁止 svg/html 内脚本执行，<img> 引用渲染不受影响
                .header("Content-Security-Policy", "sandbox")
                // 公开可共享缓存；私有仅浏览器本地缓存，避免代理层泄露
                .header(HttpHeaders.CACHE_CONTROL, publicReadable ? "public, max-age=604800" : "private, max-age=3600")
                .body(entity.getData());
    }

    /**
     * 文件分页（管理后台，不含二进制，仅管理员）。
     */
    @GetMapping("/page")
    @AdminOnly
    @Log(title = "文件管理", type = OperationType.QUERY)
    public Result<Page<SysFileVO>> page(@Valid @ModelAttribute SysFileQueryDTO query) {
        return Result.success(fileService.page(query));
    }

    /**
     * 删除单条（引用校验）：被引用且未强制时 deleted=false 返回引用明细，前端二次确认后带 force 重试。
     */
    @DeleteMapping("/{id}")
    @AdminOnly
    @Log(title = "文件管理", type = OperationType.DELETE)
    public Result<SysFileDeleteVO> remove(@PathVariable Long id,
                                          @RequestParam(value = "force", required = false, defaultValue = "false")
                                          boolean force) {
        return Result.success(fileService.remove(id, force));
    }

    /**
     * 批量删除（引用校验）：任一被引用即整体阻断，明细见返回值。
     */
    @DeleteMapping("/batch")
    @AdminOnly
    @Log(title = "文件管理", type = OperationType.DELETE)
    public Result<SysFileDeleteVO> removeBatch(@Valid @RequestBody SysFileBatchDeleteDTO dto) {
        return Result.success(fileService.removeBatch(dto.getIds(), dto.isForce()));
    }
}
