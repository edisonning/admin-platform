package com.example.admin.modules.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.example.admin.common.result.PageResult;
import com.example.admin.common.result.Result;
import com.example.admin.framework.audit.annotation.OperationLog;
import com.example.admin.framework.openapi.OpenApiConfig.PositiveId;
import com.example.admin.framework.web.filter.TraceIdFilter;
import com.example.admin.modules.system.domain.dto.CreateUserDTO;
import com.example.admin.modules.system.domain.dto.UpdateUserDTO;
import com.example.admin.modules.system.domain.dto.UserStatusDTO;
import com.example.admin.modules.system.domain.vo.RoleOptionVO;
import com.example.admin.modules.system.domain.vo.UserDetailVO;
import com.example.admin.modules.system.domain.vo.UserVO;
import com.example.admin.modules.system.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/system/users")
public class UserController {
    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @GetMapping
    @SaCheckPermission("system:user:list")
    @Operation(operationId = "listUsers", summary = "分页筛选用户")
    public Result<PageResult<UserVO>> page(@RequestParam(required = false) @Size(max = 64) String username,
                                           @RequestParam(required = false) Boolean enabled,
                                           @RequestParam(defaultValue = "1") @Positive int pageNum,
                                           @RequestParam(defaultValue = "20") @Positive @Max(200) int pageSize) {
        return Result.success(users.page(username, enabled, pageNum, pageSize), TraceIdFilter.current());
    }

    @GetMapping("/{id}")
    @SaCheckPermission("system:user:query")
    @Operation(operationId = "getUser", summary = "查询用户详情")
    public Result<UserDetailVO> detail(@PositiveId @PathVariable @Positive Long id) {
        return Result.success(users.detail(id), TraceIdFilter.current());
    }

    @GetMapping("/role-options")
    @SaCheckPermission("system:user:query")
    @Operation(operationId = "listRoleOptions", summary = "查询可授予的角色（仅管理员）")
    public Result<List<RoleOptionVO>> roleOptions() {
        return Result.success(users.roleOptions(), TraceIdFilter.current());
    }

    @PostMapping
    @SaCheckPermission("system:user:add")
    @OperationLog("system:user:add")
    @Operation(operationId = "createUser", summary = "新增用户并返回用户 ID")
    public Result<Long> create(@Valid @RequestBody CreateUserDTO input) {
        return Result.success(users.create(input), TraceIdFilter.current());
    }

    @PutMapping("/{id}")
    @SaCheckPermission("system:user:edit")
    @OperationLog("system:user:edit")
    @Operation(operationId = "updateUser", summary = "修改用户昵称或角色")
    public Result<Boolean> update(@PositiveId @PathVariable @Positive Long id, @Valid @RequestBody UpdateUserDTO input) {
        users.update(id, input);
        return Result.success(true, TraceIdFilter.current());
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("system:user:delete")
    @OperationLog("system:user:delete")
    @Operation(operationId = "deleteUser", summary = "逻辑删除用户")
    public Result<Boolean> delete(@PositiveId @PathVariable @Positive Long id) {
        users.delete(id);
        return Result.success(true, TraceIdFilter.current());
    }

    @PatchMapping("/{id}/status")
    @SaCheckPermission("system:user:status")
    @OperationLog("system:user:status")
    @Operation(operationId = "changeUserStatus", summary = "启用或停用用户")
    public Result<Boolean> changeStatus(@PositiveId @PathVariable @Positive Long id, @Valid @RequestBody UserStatusDTO input) {
        users.changeStatus(id, input.enabled());
        return Result.success(true, TraceIdFilter.current());
    }
}
