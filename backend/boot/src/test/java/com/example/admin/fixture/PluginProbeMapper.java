package com.example.admin.fixture;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PluginProbeMapper {
    Page<String> pagePermissions(Page<String> page);
    int updateWithoutWhere();
}
