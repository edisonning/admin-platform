package com.example.admin.modules.system.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.admin.common.exception.BusinessException;
import com.example.admin.common.result.PageResult;
import com.example.admin.framework.security.LoginSessions;
import com.example.admin.framework.security.context.LoginUserContext;
import com.example.admin.modules.system.domain.dto.CreateUserDTO;
import com.example.admin.modules.system.domain.dto.UpdateUserDTO;
import com.example.admin.modules.system.domain.entity.UserEntity;
import com.example.admin.modules.system.domain.vo.RoleOptionVO;
import com.example.admin.modules.system.domain.vo.UserDetailVO;
import com.example.admin.modules.system.domain.vo.UserVO;
import com.example.admin.modules.system.mapper.UserMapper;
import com.example.admin.modules.system.service.AccountAccessService;
import com.example.admin.modules.system.service.UserService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.example.admin.common.error.CommonErrorCode.*;

@Service
public class UserServiceImpl implements UserService {
    private final UserMapper users;
    private final PasswordEncoder passwords;
    private final LoginUserContext context;
    private final LoginSessions sessions;
    private final AccountAccessService accounts;

    public UserServiceImpl(UserMapper users, PasswordEncoder passwords, LoginUserContext context,
                           LoginSessions sessions, AccountAccessService accounts) {
        this.users = users;
        this.passwords = passwords;
        this.context = context;
        this.sessions = sessions;
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<UserVO> page(String username, Boolean enabled, int pageNum, int pageSize) {
        var page = users.pageUsers(new Page<>(pageNum, pageSize), username, enabled);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageNum, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetailVO detail(Long id) {
        var user = users.selectById(id);
        if (user == null) throw new BusinessException(NOT_FOUND);
        return new UserDetailVO(id, user.getUsername(), user.getNickname(), user.isEnabled(), users.roleIds(id));
    }

    @Override
    public List<RoleOptionVO> roleOptions() {
        if (!context.current().roles().contains("admin")) throw new BusinessException(FORBIDDEN);
        return users.roleOptions();
    }

    @Override
    @Transactional
    public Long create(CreateUserDTO input) {
        int bytes = input.password().getBytes(StandardCharsets.UTF_8).length;
        if (bytes < 12 || bytes > 72) throw new BusinessException(BAD_REQUEST);
        var user = new UserEntity(input.username(), input.nickname(), passwords.encode(input.password()));
        boolean grant = input.roleIds() != null && !input.roleIds().isEmpty();
        authorizeWrite(null, "system:user:add", grant);
        try {
            users.insert(user);
        } catch (DuplicateKeyException duplicate) {
            throw new BusinessException(CONFLICT);
        }
        if (grant) {
            validateRoles(input.roleIds());
            users.assignRoles(user.getId(), input.roleIds());
        }
        return user.getId();
    }

    @Override
    @Transactional
    public void update(Long id, UpdateUserDTO input) {
        authorizeWrite(id, "system:user:edit", input.roleIds() != null);
        users.updateNickname(id, input.nickname());
        if (input.roleIds() == null) return;
        var codes = validateRoles(input.roleIds());
        if (context.current().id() == id && !codes.contains("admin")) throw new BusinessException(FORBIDDEN);
        users.removeRoles(id);
        if (!input.roleIds().isEmpty()) users.assignRoles(id, input.roleIds());
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (context.current().id() == id) throw new BusinessException(FORBIDDEN);
        authorizeWrite(id, "system:user:delete", false);
        users.deleteById(id);
        sessions.revoke(id);
    }

    @Override
    @Transactional
    public void changeStatus(Long id, boolean enabled) {
        if (!enabled && context.current().id() == id) throw new BusinessException(FORBIDDEN);
        authorizeWrite(id, "system:user:status", false);
        if (!enabled) {
            accounts.disable(id);
        } else if (!users.lockById(id).enabled()) {
            sessions.revokeBeforeEnable(id);
            users.enable(id);
        }
    }

    private void authorizeWrite(Long target, String permission, boolean changesRoles) {
        long actor = context.current().id();
        // Lock in ID order, then recheck grants: a concurrent demotion may have won since authentication.
        if (target != null && target < actor) lockTarget(target);
        var operator = users.lockById(actor);
        if (operator == null || !operator.enabled()) throw new BusinessException(UNAUTHENTICATED);
        if (target != null && target > actor) lockTarget(target);
        if (!users.permissions(actor).contains(permission)) throw new BusinessException(FORBIDDEN);
        if (users.roles(actor).contains("admin")) return;
        if (changesRoles || target != null && users.roles(target).contains("admin")) {
            throw new BusinessException(FORBIDDEN);
        }
    }

    private void lockTarget(long id) {
        if (users.lockById(id) == null) throw new BusinessException(NOT_FOUND);
    }

    private List<String> validateRoles(List<Long> roleIds) {
        if (roleIds.isEmpty()) return List.of();
        var codes = users.lockRoleCodes(roleIds);
        if (codes.size() != roleIds.size()) throw new BusinessException(BAD_REQUEST);
        return codes;
    }
}
