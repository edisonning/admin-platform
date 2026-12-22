package com.example.admin.modules.system.service;

import com.example.admin.common.result.PageResult;
import com.example.admin.modules.system.domain.dto.CreateUserDTO;
import com.example.admin.modules.system.domain.dto.UpdateUserDTO;
import com.example.admin.modules.system.domain.vo.RoleOptionVO;
import com.example.admin.modules.system.domain.vo.UserDetailVO;
import com.example.admin.modules.system.domain.vo.UserVO;

import java.util.List;

public interface UserService {
    PageResult<UserVO> page(String username, Boolean enabled, int pageNum, int pageSize);
    UserDetailVO detail(Long id);
    List<RoleOptionVO> roleOptions();
    Long create(CreateUserDTO input);
    void update(Long id, UpdateUserDTO input);
    void delete(Long id);
    void changeStatus(Long id, boolean enabled);
}
