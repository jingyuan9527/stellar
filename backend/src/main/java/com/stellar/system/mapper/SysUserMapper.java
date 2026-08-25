package com.stellar.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.system.entity.SysUser;
import org.apache.ibatis.annotations.Select;

public interface SysUserMapper extends BaseMapper<SysUser> {

    /**
     * 按用户名计数（含逻辑删除行，绕过 @TableLogic）。
     * <p>username 列有 UNIQUE 约束，逻辑删除不释放用户名，注册/建号前必须查此口径防撞唯一索引。
     */
    @Select("SELECT COUNT(*) FROM sys_user WHERE username = #{username}")
    int countByUsernameIncludeDeleted(String username);
}
