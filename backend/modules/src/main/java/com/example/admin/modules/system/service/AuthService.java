package com.example.admin.modules.system.service;

import com.example.admin.modules.system.domain.dto.LoginDTO;
import com.example.admin.modules.system.domain.vo.CurrentUserVO;
import com.example.admin.modules.system.domain.vo.LoginVO;
import com.example.admin.modules.system.domain.vo.MenuVO;

import java.util.List;

public interface AuthService {
    LoginVO login(LoginDTO input);
    CurrentUserVO currentUser();
    List<MenuVO> menus();
    void logout();
}
