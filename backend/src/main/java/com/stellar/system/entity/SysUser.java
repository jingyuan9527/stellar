package com.stellar.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_user")
public class SysUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    @JsonIgnore
    private String password;

    private String nickname;

    private String avatar;

    /** 邮箱：注册填写或自助绑定，验证码找回密码的收件地址 */
    private String email;

    private Integer status;

    /** 角色：admin=管理员（@AdminOnly 接口唯一判定来源） user=普通用户 */
    private String role;

    /** 是否强制改密：1=默认口令首次登录需强制改密，改密成功后清 0 */
    private Integer mustChangePassword;

    @TableLogic
    @JsonIgnore
    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
