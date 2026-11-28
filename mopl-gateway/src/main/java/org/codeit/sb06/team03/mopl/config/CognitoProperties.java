package org.codeit.sb06.team03.mopl.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

@ConfigurationProperties(prefix = "mopl.cognito")
public record CognitoProperties(
        String region,
        String userPoolId,
        String clientId,
        String clientSecret,
        String domain,
        String callbackUri,
        String redirectAfterLogin,
        boolean cookieSecure,
        long refreshTokenMaxAgeSeconds
) {
    public String resolvedRegion() {
        return StringUtils.hasText(region) ? region : "ap-northeast-2";
    }

    public boolean hasClientSecret() {
        return StringUtils.hasText(clientSecret);
    }

    public String domainBaseUrl() {
        if (!StringUtils.hasText(domain)) {
            throw new IllegalStateException("Cognito Hosted UI domain (mopl.cognito.domain) is not configured.");
        }
        String trimmed = domain.trim();
        if (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        return "https://" + trimmed;
    }

    public String resolvedRedirectAfterLogin() {
        return StringUtils.hasText(redirectAfterLogin) ? redirectAfterLogin : "/";
    }

    public long resolvedRefreshTokenMaxAgeSeconds() {
        return refreshTokenMaxAgeSeconds > 0 ? refreshTokenMaxAgeSeconds : 2592000L;
    }
}
