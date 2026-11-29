package org.codeit.sb06.team03.mopl.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "mopl.jwt")
public record MoplJwtProperties(
        String jwkSetUri,
        String issuer
) {
}
