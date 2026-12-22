package com.example.admin.framework.security.port;

import com.example.admin.framework.security.model.LoginUser;

import java.util.Optional;

public interface UserIdentityProvider {
    Optional<LoginUser> findEnabled(long userId);
}
