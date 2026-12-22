package com.example.admin.framework.cache;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.time.Duration;
import java.util.Optional;

@Component
public final class CacheClient {
    private final StringRedisTemplate redis;

    public CacheClient(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void put(String key, String value, Duration ttl) {
        Assert.isTrue(ttl.toMillis() > 0, "缓存有效期至少为 1 毫秒");
        redis.opsForValue().set(cacheKey(key), value, ttl);
    }

    public Optional<String> get(String key) {
        return Optional.ofNullable(redis.opsForValue().get(cacheKey(key)));
    }

    public void delete(String key) {
        redis.delete(cacheKey(key));
    }

    private static String cacheKey(String key) {
        Assert.hasText(key, "缓存键不能为空");
        return "admin-platform:cache:" + key;
    }
}
