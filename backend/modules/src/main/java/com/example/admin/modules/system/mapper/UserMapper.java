package com.example.admin.modules.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.admin.modules.system.domain.entity.UserEntity;
import com.example.admin.modules.system.domain.vo.MenuVO;
import com.example.admin.modules.system.domain.vo.RoleOptionVO;
import com.example.admin.modules.system.domain.vo.UserVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserMapper extends BaseMapper<UserEntity> {
    Integer acquireSessionLock(@Param("id") long id);
    Integer releaseSessionLock(@Param("id") long id);
    UserEntity lockByUsername(@Param("username") String username);
    List<String> permissions(@Param("userId") long userId);
    List<String> roles(@Param("userId") long userId);
    List<MenuVO> menus(@Param("userId") long userId);
    void disable(@Param("userId") long userId);
    boolean hasUsers();
    int grantAdminRole(@Param("userId") long userId);

    Page<UserVO> pageUsers(Page<UserVO> page, @Param("username") String username, @Param("enabled") Boolean enabled);
    UserVO lockById(@Param("id") long id);
    void updateNickname(@Param("id") long id, @Param("nickname") String nickname);
    void enable(@Param("id") long id);
    List<RoleOptionVO> roleOptions();
    List<Long> roleIds(@Param("userId") long userId);
    List<String> lockRoleCodes(@Param("roleIds") List<Long> roleIds);
    void removeRoles(@Param("userId") long userId);
    void assignRoles(@Param("userId") long userId, @Param("roleIds") List<Long> roleIds);
}
