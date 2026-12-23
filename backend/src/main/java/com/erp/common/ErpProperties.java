package com.erp.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("erp")
public record ErpProperties(
        String jwtSecret,
        int accessTokenMinutes,
        int refreshTokenDays,
        boolean secureCookies,
        String adminPassword,
        boolean demoData) {
}
