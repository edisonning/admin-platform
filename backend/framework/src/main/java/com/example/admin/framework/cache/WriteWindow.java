package com.example.admin.framework.cache;

import com.example.admin.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.time.Duration;
import java.util.List;

import static com.example.admin.common.error.CommonErrorCode.DUPLICATE_REQUEST;
import static com.example.admin.common.error.CommonErrorCode.RATE_LIMITED;

@Component
public final class WriteWindow {
    private static final RedisScript<Long> COUNT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            return count
            """, Long.class);
    private final StringRedisTemplate redis;
    private final int limit;

    public WriteWindow(StringRedisTemplate redis, @Value("${admin.write.max-per-minute:60}") int limit) {
        Assert.isTrue(limit > 0, "每分钟写入上限必须为正数");
        this.redis = redis;
        this.limit = limit;
    }

    public void reserve(long actor, String operation, String requestKey) {
        String prefix = "admin-platform:write:" + actor + ":" + operation;
        if (redis.execute(COUNT, List.of(prefix + ":count")) > limit) {
            throw new BusinessException(RATE_LIMITED);
        }
        // Reserve before executing. Even a timeout can mean the transaction committed.
        if (requestKey != null && !Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(
                prefix + ":once:" + requestKey, "1", Duration.ofSeconds(30)))) {
            throw new BusinessException(DUPLICATE_REQUEST);
        }
    }
}
