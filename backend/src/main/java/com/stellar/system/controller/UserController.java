package com.stellar.system.controller;

import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.system.dto.BindEmailDTO;
import com.stellar.system.dto.ChangePasswordRequest;
import com.stellar.system.dto.CreateUserDTO;
import com.stellar.system.entity.SysUser;
import com.stellar.enums.OperationType;
import com.stellar.system.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/info")
    @Log(title = "用户管理", type = OperationType.QUERY)
    public Result<SysUser> info() {
        return Result.success(userService.getCurrentUser());
    }

    /** 全量用户列表（含邮箱）：管理员用户管理页与记忆管理下拉专用，非管理员禁读。 */
    @GetMapping("/list")
    @AdminOnly
    @Log(title = "用户管理", type = OperationType.QUERY)
    public Result<List<SysUser>> list() {
        return Result.success(userService.listAll());
    }

    @PostMapping("/change-password")
    @Log(title = "用户管理", type = OperationType.UPDATE)
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(request);
        return Result.success();
    }

    /** 当前登录用户绑定/更新自己的邮箱（找回密码收件地址，老账号由此补录） */
    @PostMapping("/email")
    @Log(title = "用户管理", type = OperationType.UPDATE)
    public Result<Void> bindEmail(@Valid @RequestBody BindEmailDTO dto) {
        userService.bindEmail(dto);
        return Result.success();
    }

    // ---------- 以下为管理员操作（@AdminOnly 切面校验 sys_user.role） ----------

    /** 调整用户角色（admin/user）：不能改自己，降级最后一个可用管理员被拒 */
    @PutMapping("/{id}/role/{role}")
    @AdminOnly
    @Log(title = "用户管理", type = OperationType.UPDATE)
    public Result<Void> updateRole(@PathVariable Long id, @PathVariable String role) {
        userService.updateRole(id, role);
        return Result.success();
    }

    @PostMapping("/create")
    @AdminOnly
    @Log(title = "用户管理", type = OperationType.INSERT)
    public Result<Map<String, Object>> create(@Valid @RequestBody CreateUserDTO dto) {
        SysUser user = userService.createUser(dto);
        // 返回 id/username 供前端刷新列表；不回传任何口令
        return Result.success(Map.of("id", user.getId(), "username", user.getUsername()));
    }

    @PutMapping("/{id}/status/{status}")
    @AdminOnly
    @Log(title = "用户管理", type = OperationType.UPDATE)
    public Result<Void> updateStatus(@PathVariable Long id, @PathVariable Integer status) {
        userService.updateStatus(id, status);
        return Result.success();
    }

    /** 重置为系统初始密码并强制改密；返回明文口令供管理员一次性展示给用户 */
    @PostMapping("/{id}/reset-password")
    @AdminOnly
    @Log(title = "用户管理", type = OperationType.UPDATE)
    public Result<String> resetPassword(@PathVariable Long id) {
        return Result.success(userService.resetPassword(id));
    }

    @DeleteMapping("/{id}")
    @AdminOnly
    @Log(title = "用户管理", type = OperationType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        userService.deleteUser(id);
        return Result.success();
    }
}
