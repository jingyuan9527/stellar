package com.stellar.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.FileUrls;
import com.stellar.system.entity.SysProfile;
import com.stellar.system.entity.SysUser;
import com.stellar.system.mapper.SysProfileMapper;
import com.stellar.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * system 模块文件引用：个人主页头像 + 用户头像（URL 形如 /file/{id}）。
 */
@Component
@RequiredArgsConstructor
public class ProfileFileReferenceProvider implements FileReferenceProvider {

    private final SysProfileMapper profileMapper;
    private final SysUserMapper sysUserMapper;

    @Override
    public List<String> findReferences(Collection<Long> fileIds) {
        List<String> refs = new ArrayList<>();
        for (SysProfile p : profileMapper.selectList(new LambdaQueryWrapper<SysProfile>()
                .like(SysProfile::getAvatar, "/file/"))) {
            if (matches(fileIds, p.getAvatar())) {
                refs.add("个人主页头像");
            }
        }
        for (SysUser u : sysUserMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .like(SysUser::getAvatar, "/file/"))) {
            if (matches(fileIds, u.getAvatar())) {
                refs.add("用户「" + u.getUsername() + "」头像");
            }
        }
        return refs;
    }

    static boolean matches(Collection<Long> fileIds, String url) {
        Long id = FileUrls.extractFileId(url);
        return id != null && fileIds.contains(id);
    }
}
