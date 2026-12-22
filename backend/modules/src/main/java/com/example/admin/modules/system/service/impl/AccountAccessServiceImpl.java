package com.example.admin.modules.system.service.impl;

import com.example.admin.framework.security.LoginSessions;
import com.example.admin.modules.system.mapper.UserMapper;
import com.example.admin.modules.system.service.AccountAccessService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountAccessServiceImpl implements AccountAccessService {
    private final UserMapper users;
    private final LoginSessions sessions;

    public AccountAccessServiceImpl(UserMapper users, LoginSessions sessions) {
        this.users = users;
        this.sessions = sessions;
    }

    @Override
    @Transactional
    public void disable(long userId) {
        users.disable(userId);
        sessions.revoke(userId);
    }
}
