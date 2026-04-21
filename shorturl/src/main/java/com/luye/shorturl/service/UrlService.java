package com.luye.shorturl.service;

import com.luye.shorturl.dto.CreateShortUrlResponse;
import com.luye.shorturl.entity.UrlMapping;
import com.luye.shorturl.repository.UrlMappingRepository;
import com.luye.shorturl.util.Base62Encoder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Service
public class UrlService {

    private static final Logger log = LoggerFactory.getLogger(UrlService.class);
    private static final int MAX_RETRY = 10;
    private static final String CACHE_PREFIX = "url:";
    private static final long CACHE_TTL_HOURS = 24;

    @Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    private final UrlMappingRepository urlMappingRepository;
    private final StringRedisTemplate redisTemplate;

    public UrlService(UrlMappingRepository urlMappingRepository, StringRedisTemplate redisTemplate) {
        this.urlMappingRepository = urlMappingRepository;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 创建短链接。
     * 冲突处理策略：使用 MD5(url + salt) 生成 Base62 短码，
     * 若短码已存在，则递增 salt 重试，最多重试 MAX_RETRY 次。
     */
    @Transactional
    public CreateShortUrlResponse createShortUrl(String originalUrl) {
        for (int attempt = 0; attempt < MAX_RETRY; attempt++) {
            long salt = Base62Encoder.nextSalt();
            String shortCode = Base62Encoder.generateShortCode(originalUrl, salt);

            if (!urlMappingRepository.existsByShortCode(shortCode)) {
                UrlMapping mapping = new UrlMapping();
                mapping.setShortCode(shortCode);
                mapping.setOriginalUrl(originalUrl);
                urlMappingRepository.save(mapping);

                String shortUrl = baseUrl + "/" + shortCode;
                return new CreateShortUrlResponse(shortCode, shortUrl);
            }
            log.warn("Short code collision detected, retrying (attempt {})", attempt + 1);
        }
        throw new RuntimeException("Failed to generate unique short code after " + MAX_RETRY + " attempts");
    }

    /**
     * 根据短码获取原始 URL，优先查 Redis 缓存，miss 时查数据库并回填缓存。
     */
    public Optional<String> getOriginalUrl(String shortCode) {
        String cacheKey = CACHE_PREFIX + shortCode;
        String cachedUrl = redisTemplate.opsForValue().get(cacheKey);
        if (cachedUrl != null) {
            return Optional.of(cachedUrl);
        }

        Optional<UrlMapping> mapping = urlMappingRepository.findByShortCode(shortCode);
        if (mapping.isPresent()) {
            String originalUrl = mapping.get().getOriginalUrl();
            redisTemplate.opsForValue().set(cacheKey, originalUrl, CACHE_TTL_HOURS, TimeUnit.HOURS);
            return Optional.of(originalUrl);
        }
        return Optional.empty();
    }
}
