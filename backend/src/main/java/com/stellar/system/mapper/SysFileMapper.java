package com.stellar.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.system.entity.SysFile;
import org.apache.ibatis.annotations.Select;

/**
 * 文件 Mapper
 */
public interface SysFileMapper extends BaseMapper<SysFile> {

    /**
     * 按主键查全字段（含 data 二进制，绕过 @TableField(select=false)）。
     * <p>仅文件读取接口调用，避免列表查询误加载大字段。
     * <p>必须查出 user_id/is_public：FileController 归属校验与公开可见性判断依赖这两列，
     * 漏选会导致私有/公开文件全部 403。
     */
    @Select("SELECT id, original_name, ext, content_type, size, data, user_id, is_public, create_time FROM sys_file WHERE id = #{id}")
    SysFile selectFullById(Long id);
}
