package com.luye.shorturl.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis 的 IP 级别速率限制服务。
 * 使用滑动窗口计数器方案：每个 IP 对应一个 key，设置 TTL 为窗口时间。
 */
@Service
public class RateLimitService {

    private static final String KEY_PREFIX = "rate_limit:";
    private static final int MAX_REQUESTS = 10;
    private static final int WINDOW_SECONDS = 60;

    private final StringRedisTemplate redisTemplate;

    public RateLimitService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 检查指定 IP 是否超过速率限制。
     *
     * @return true 表示允许请求，false 表示被限流
     */
    public boolean allowRequest(String ip) {
        String key = KEY_PREFIX + ip;
        String countStr = redisTemplate.opsForValue().get(key);
        int count = countStr != null ? Integer.parseInt(countStr) : 0;

        if (count >= MAX_REQUESTS) {
            return false;
        }

        Long newCount = redisTemplate.opsForValue().increment(key);
        if (newCount != null && newCount == 1) {
            redisTemplate.expire(key, WINDOW_SECONDS, TimeUnit.SECONDS);
        }
        return true;
    }

    public int getMaxRequests() {
        return MAX_REQUESTS;
    }

    public int getWindowSeconds() {
        return WINDOW_SECONDS;
    }
}
