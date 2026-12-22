package com.smartportal.config;

import lombok.Data;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "portal")
public class PortalProperties {

    private String brand = "Smart Portal";

    private String uploadDir = "./data/uploads";

    private String uploadUrlPrefix = "/uploads";

    private Jwt jwt = new Jwt();

    /** 允许的前端来源；生产环境建议改为具体域名，如 https://portal.example.com */
    private List<String> corsOrigins = List.of("*");

    /** 敏感信息加密密钥；留空则派生自 JWT 密钥（生产环境应通过 PORTAL_CRYPTO_KEY 单独配置） */
    private String cryptoKey;

    @Data
    public static class Jwt {
        private String secret;
        private long expireMinutes = 720;
    }
}
