package com.example.admin.framework.security.config;

import cn.dev33.satoken.stp.StpInterface;
import com.example.admin.framework.security.context.LoginUserContext;
import org.springframework.stereotype.Component;

import java.util.List;

/** Only the authenticated subject can supply permissions for this request. */
@Component
public class SessionPermissions implements StpInterface {
    private final LoginUserContext context;

    public SessionPermissions(LoginUserContext context) {
        this.context = context;
    }

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        var user = context.current();
        return Long.toString(user.id()).equals(loginId.toString()) ? user.permissions() : List.of();
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        var user = context.current();
        return Long.toString(user.id()).equals(loginId.toString()) ? user.roles() : List.of();
    }
}
