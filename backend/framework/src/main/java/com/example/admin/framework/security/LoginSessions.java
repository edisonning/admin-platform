package com.example.admin.framework.security;

import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.example.admin.framework.security.port.SessionChangeLock;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class LoginSessions {
    private final SaTokenConfig config;
    private final SessionChangeLock lock;

    public LoginSessions(SaTokenConfig config, SessionChangeLock lock) {
        this.config = config;
        this.lock = lock;
    }

    public String signIn(long userId) {
        var params = new SaLoginParameter(config);
        String token = StpUtil.getStpLogic().createTokenValue(userId, params.getDeviceType(), params.getTimeout(), null);
        afterCommit(userId, () -> StpUtil.login(userId, params.setToken(token)));
        return token;
    }

    public long lifetimeSeconds() {
        return config.getTimeout();
    }

    public void signOut() {
        StpUtil.logout();
    }

    public void revoke(long userId) {
        afterCommit(userId, () -> StpUtil.logout(userId));
    }

    /** A previous disable may have committed just before a Redis outage. */
    public void revokeBeforeEnable(long userId) {
        lock.hold(userId);
        StpUtil.logout(userId);
    }

    private void afterCommit(long userId, Runnable change) {
        lock.hold(userId);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                change.run();
            }
        });
    }
}
