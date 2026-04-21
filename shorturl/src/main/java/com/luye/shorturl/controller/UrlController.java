package com.luye.shorturl.controller;

import com.luye.shorturl.dto.CreateShortUrlRequest;
import com.luye.shorturl.dto.CreateShortUrlResponse;
import com.luye.shorturl.exception.BadRequestException;
import com.luye.shorturl.exception.RateLimitExceededException;
import com.luye.shorturl.service.RateLimitService;
import com.luye.shorturl.service.UrlService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.regex.Pattern;

@RestController
public class UrlController {

    private static final Pattern URL_PATTERN = Pattern.compile(
        "^https?://[\\w\\-]+(\\.[\\w\\-]+)+(:\\d+)?(/\\S*)?$",
        Pattern.CASE_INSENSITIVE
    );

    private final UrlService urlService;
    private final RateLimitService rateLimitService;

    public UrlController(UrlService urlService, RateLimitService rateLimitService) {
        this.urlService = urlService;
        this.rateLimitService = rateLimitService;
    }

    /**
     * POST /links — 创建短链接
     */
    @PostMapping("/links")
    public ResponseEntity<CreateShortUrlResponse> createShortLink(
            @Valid @RequestBody CreateShortUrlRequest request,
            HttpServletRequest httpRequest) {

        String clientIp = getClientIp(httpRequest);
        if (!rateLimitService.allowRequest(clientIp)) {
            throw new RateLimitExceededException(
                "速率限制：同一 IP 在 " + rateLimitService.getWindowSeconds() + " 秒内最多请求 "
                + rateLimitService.getMaxRequests() + " 次");
        }

        String url = request.getUrl().trim();
        if (!URL_PATTERN.matcher(url).matches()) {
            throw new BadRequestException("URL 格式无效，仅支持 http/https 协议");
        }

        CreateShortUrlResponse response = urlService.createShortUrl(url);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * GET /:short_code — 重定向到原始 URL
     */
    @GetMapping("/{shortCode}")
    public ResponseEntity<?> redirect(@PathVariable String shortCode) {
        return urlService.getOriginalUrl(shortCode)
                .map(originalUrl -> ResponseEntity
                        .status(HttpStatus.FOUND)
                        .location(URI.create(originalUrl))
                        .<Object>build())
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty()) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty()) {
            ip = request.getRemoteAddr();
        }
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }
}
