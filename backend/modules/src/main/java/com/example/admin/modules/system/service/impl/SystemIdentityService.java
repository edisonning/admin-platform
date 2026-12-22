package com.example.admin.modules.system.service.impl;

import com.example.admin.framework.security.model.LoginUser;
import com.example.admin.framework.security.port.UserIdentityProvider;
import com.example.admin.modules.system.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class SystemIdentityService implements UserIdentityProvider {
    private final UserMapper users;

    public SystemIdentityService(UserMapper users) {
        this.users = users;
    }

    @Override
    public Optional<LoginUser> findEnabled(long userId) {
        var user = users.selectById(userId);
        if (user == null || !user.isEnabled()) return Optional.empty();
        return Optional.of(new LoginUser(userId, user.getUsername(), user.getNickname(),
                users.roles(userId), users.permissions(userId)));
    }
}
