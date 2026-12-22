package com.example.admin.modules.system.service.impl;

import com.example.admin.common.exception.BusinessException;
import com.example.admin.framework.security.LoginSessions;
import com.example.admin.framework.security.context.LoginUserContext;
import com.example.admin.modules.system.domain.dto.LoginDTO;
import com.example.admin.modules.system.domain.vo.CurrentUserVO;
import com.example.admin.modules.system.domain.vo.LoginVO;
import com.example.admin.modules.system.domain.vo.MenuVO;
import com.example.admin.modules.system.mapper.UserMapper;
import com.example.admin.modules.system.service.AuthService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static com.example.admin.common.error.CommonErrorCode.BAD_REQUEST;
import static com.example.admin.common.error.CommonErrorCode.INVALID_CREDENTIALS;

@Service
public class AuthServiceImpl implements AuthService {
    private final UserMapper users;
    private final PasswordEncoder passwords;
    private final String unknownUserHash;
    private final LoginUserContext context;
    private final LoginSessions sessions;

    public AuthServiceImpl(UserMapper users, PasswordEncoder passwords,
                           LoginUserContext context, LoginSessions sessions) {
        this.context = context;
        this.sessions = sessions;
        this.users = users;
        this.passwords = passwords;
        this.unknownUserHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Override
    public CurrentUserVO currentUser() {
        var user = context.current();
        return new CurrentUserVO(user.id(), user.username(), user.nickname(), user.roles(), user.permissions());
    }

    @Override
    public List<MenuVO> menus() {
        return users.menus(context.current().id());
    }

    @Override
    public void logout() {
        sessions.signOut();
    }

    @Override
    @Transactional
    public LoginVO login(LoginDTO input) {
        if (input.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(BAD_REQUEST);
        }
        // Serialize concurrent replacements for the same account across application instances.
        var user = users.lockByUsername(input.username());
        String hash = user == null ? unknownUserHash : user.getPasswordHash();
        if (!passwords.matches(input.password(), hash) || user == null || !user.isEnabled()) {
            throw new BusinessException(INVALID_CREDENTIALS);
        }
        return new LoginVO(sessions.signIn(user.getId()), sessions.lifetimeSeconds());
    }
}
