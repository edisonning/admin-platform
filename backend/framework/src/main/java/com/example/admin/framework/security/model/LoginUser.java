package com.example.admin.framework.security.model;

import java.util.List;

public record LoginUser(long id, String username, String nickname, List<String> roles, List<String> permissions) {
    public LoginUser {
        roles = List.copyOf(roles);
        permissions = List.copyOf(permissions);
    }
}
