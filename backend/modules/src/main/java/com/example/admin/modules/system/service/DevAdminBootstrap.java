package com.example.admin.modules.system.service;

import com.example.admin.modules.system.domain.entity.UserEntity;
import com.example.admin.modules.system.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Service
@Profile("dev & !prod")
public class DevAdminBootstrap implements ApplicationRunner {
    private final UserMapper users;
    private final PasswordEncoder passwords;
    private final String password;

    public DevAdminBootstrap(UserMapper users, PasswordEncoder passwords,
                             @Value("${admin.bootstrap.password:}") String password) {
        this.users = users;
        this.passwords = passwords;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (password.isBlank() || users.hasUsers()) return;
        if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("初始密码至少 12 个字符，UTF-8 编码不超过 72 字节");
        }
        var user = new UserEntity("admin", "管理员", passwords.encode(password));
        users.insert(user);
        if (users.grantAdminRole(user.getId()) != 1) {
            throw new IllegalStateException("缺少初始管理员角色");
        }
    }
}
