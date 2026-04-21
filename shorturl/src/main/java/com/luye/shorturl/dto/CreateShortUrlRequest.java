package com.luye.shorturl.dto;

import jakarta.validation.constraints.NotBlank;

public class CreateShortUrlRequest {

    @NotBlank(message = "URL 不能为空")
    private String url;

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
}
