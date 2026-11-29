package org.codeit.sb06.team03.mopl.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.RemoteJWKSet;
import com.nimbusds.jose.proc.JWSKeySelector;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jwt.proc.ConfigurableJWTProcessor;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Component
public class CognitoJwtVerifier {

    private final ConfigurableJWTProcessor<SecurityContext> jwtProcessor;

    public CognitoJwtVerifier(MoplJwtProperties properties) {
        this.jwtProcessor = createJwtProcessor(properties.jwkSetUri(), properties.issuer());
    }

    private ConfigurableJWTProcessor<SecurityContext> createJwtProcessor(String jwkSetUri, String expectedIssuer) {
        if (!StringUtils.hasText(jwkSetUri) || jwkSetUri.contains("//.well-known")) {
            log.warn("Cognito JWKS URI is not configured (value: {}). RS256 JWT verification is disabled (fail-closed).", jwkSetUri);
            return null;
        }

        try {
            ConfigurableJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
            JWKSource<SecurityContext> keySource = new RemoteJWKSet<>(new URI(jwkSetUri).toURL());
            JWSKeySelector<SecurityContext> keySelector = new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keySource);
            processor.setJWSKeySelector(keySelector);

            JWTClaimsSet.Builder exactClaimsBuilder = new JWTClaimsSet.Builder()
                    .claim("token_use", "access");
            Set<String> requiredClaims = new HashSet<>(Set.of("sub", "exp", "token_use"));

            if (StringUtils.hasText(expectedIssuer) && !expectedIssuer.endsWith("/")) {
                exactClaimsBuilder.issuer(expectedIssuer);
                requiredClaims.add("iss");
            }

            processor.setJWTClaimsSetVerifier(
                    new DefaultJWTClaimsVerifier<>(exactClaimsBuilder.build(), requiredClaims)
            );

            log.info("Initialized downstream Cognito JWKS verifier with URI: {}, issuer: {}", jwkSetUri, expectedIssuer);
            return processor;
        } catch (Exception e) {
            log.warn("Failed to initialize Cognito RemoteJWKSet for URI: {}. RS256 verification will fail.", jwkSetUri, e);
            return null;
        }
    }

    public Optional<VerifiedJwtUser> verify(String rawToken) {
        if (!StringUtils.hasText(rawToken)) {
            return Optional.empty();
        }
        if (jwtProcessor == null) {
            log.warn("JWT received but Cognito JWKS processor is not configured.");
            return Optional.empty();
        }

        String token = rawToken.trim();
        if (token.startsWith("Bearer ")) {
            token = token.substring(7).trim();
        }
        if (!StringUtils.hasText(token)) {
            return Optional.empty();
        }

        try {
            SignedJWT signedJWT = SignedJWT.parse(token);
            JWSAlgorithm algorithm = signedJWT.getHeader().getAlgorithm();
            if (!JWSAlgorithm.RS256.equals(algorithm)) {
                log.warn("Disallowed JWT algorithm detected: {}", algorithm);
                return Optional.empty();
            }

            JWTClaimsSet claimsSet = jwtProcessor.process(signedJWT, null);
            Date expiration = claimsSet.getExpirationTime();
            if (expiration == null || !expiration.after(new Date())) {
                log.debug("JWT token expired.");
                return Optional.empty();
            }

            UUID userId = UUID.fromString(claimsSet.getSubject());
            String role = extractRole(claimsSet);
            return Optional.of(new VerifiedJwtUser(userId, role));
        } catch (Exception e) {
            log.debug("Cognito JWT verification failed: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private String extractRole(JWTClaimsSet claimsSet) {
        try {
            Object groupsClaim = claimsSet.getClaim("cognito:groups");
            if (groupsClaim instanceof List<?> groups) {
                for (Object group : groups) {
                    if (group == null) {
                        continue;
                    }
                    String groupName = group.toString().trim();
                    if ("ADMIN".equalsIgnoreCase(groupName) || "ROLE_ADMIN".equalsIgnoreCase(groupName)) {
                        return "ROLE_ADMIN";
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Failed to extract cognito:groups from JWT claims: {}", e.getMessage());
        }
        return "ROLE_USER";
    }
}
