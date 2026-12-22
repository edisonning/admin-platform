package com.example.admin.framework.mybatis;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Component
public class TimestampHandler implements MetaObjectHandler {
    @Override
    public void insertFill(MetaObject entity) {
        var now = LocalDateTime.now(ZoneOffset.UTC);
        strictInsertFill(entity, "createdAt", LocalDateTime.class, now);
        strictInsertFill(entity, "updatedAt", LocalDateTime.class, now);
    }

    @Override
    public void updateFill(MetaObject entity) {
        setFieldValByName("updatedAt", LocalDateTime.now(ZoneOffset.UTC), entity);
    }
}
