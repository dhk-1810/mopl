package org.codeit.sb06.team03.mopl.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

@ConfigurationProperties(prefix = "mopl.cognito")
public record CognitoProperties(
        String region,
        String userPoolId,
        String accessKey,
        String secretKey
) {
    public String resolvedRegion() {
        return StringUtils.hasText(region) ? region : "ap-northeast-2";
    }

    public boolean hasStaticCredentials() {
        return StringUtils.hasText(accessKey) && StringUtils.hasText(secretKey);
    }
}
