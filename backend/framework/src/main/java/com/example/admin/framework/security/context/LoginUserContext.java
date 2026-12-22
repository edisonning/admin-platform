package com.example.admin.framework.security.context;

import cn.dev33.satoken.stp.StpUtil;
import com.example.admin.common.exception.BusinessException;
import com.example.admin.framework.security.model.LoginUser;
import com.example.admin.framework.security.port.UserIdentityProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

import static com.example.admin.common.error.CommonErrorCode.UNAUTHENTICATED;

@Component
@RequestScope
public class LoginUserContext {
    private final UserIdentityProvider identities;
    private LoginUser user;

    public LoginUserContext(UserIdentityProvider identities) {
        this.identities = identities;
    }

    public LoginUser current() {
        if (user != null) return user;
        long userId = StpUtil.getLoginIdAsLong();
        user = identities.findEnabled(userId).orElseThrow(() -> {
            StpUtil.logout(userId);
            return new BusinessException(UNAUTHENTICATED);
        });
        return user;
    }
}
