package com.example.admin;

import com.example.admin.framework.cache.CacheClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("test")
class CacheClientTest extends IntegrationTest {
    @Autowired CacheClient cache;

    @Test
    void valuesCanBeDeletedAndExpireWithoutManualCleanup() {
        String key = "test:" + UUID.randomUUID();
        cache.put(key, "原值", Duration.ofSeconds(30));
        assertThat(cache.get(key)).contains("原值");
        cache.delete(key);
        assertThat(cache.get(key)).isEmpty();
        cache.put(key, "短期", Duration.ofMillis(250));
        assertThat(cache.get(key)).contains("短期");
        await().atMost(Duration.ofSeconds(4)).untilAsserted(() -> assertThat(cache.get(key)).isEmpty());
    }

    @Test
    void zeroTtlCannotCreatePermanentKeys() {
        assertThatIllegalArgumentException().isThrownBy(() -> cache.put("test:bad", "v", Duration.ZERO));
    }
}
