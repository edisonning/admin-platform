package com.example.admin.modules.system.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.example.admin.common.result.Result;
import com.example.admin.framework.web.filter.TraceIdFilter;
import com.example.admin.modules.system.domain.dto.LoginDTO;
import com.example.admin.modules.system.domain.vo.CurrentUserVO;
import com.example.admin.modules.system.domain.vo.LoginVO;
import com.example.admin.modules.system.domain.vo.MenuVO;
import com.example.admin.modules.system.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @GetMapping("/me")
    @Operation(operationId = "getCurrentUser", summary = "当前用户与操作权限")
    public Result<CurrentUserVO> me() {
        return Result.success(auth.currentUser(), TraceIdFilter.current());
    }

    @GetMapping("/menus")
    @Operation(operationId = "getCurrentMenus", summary = "当前账号可见菜单")
    public Result<List<MenuVO>> menus() {
        return Result.success(auth.menus(), TraceIdFilter.current());
    }

    @PostMapping("/logout")
    @Operation(operationId = "logout", summary = "退出登录")
    public Result<Boolean> logout() {
        auth.logout();
        return Result.success(true, TraceIdFilter.current());
    }

    @SaIgnore
    @PostMapping("/login")
    @Operation(operationId = "login", summary = "单端登录")
    @ApiResponse(responseCode = "200", description = "登录成功", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "请求参数不合法",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ResultError")))
    @ApiResponse(responseCode = "401", description = "账号或密码错误",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ResultError")))
    public Result<LoginVO> login(@Valid @RequestBody LoginDTO input) {
        return Result.success(auth.login(input), TraceIdFilter.current());
    }
}
