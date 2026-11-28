package org.codeit.sb06.team03.mopl.filter;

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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    private static final String INTERNAL_PATH_PATTERN = "/api/users/internal/**";

    private final ConfigurableJWTProcessor<SecurityContext> jwtProcessor;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    // 퍼블릭 허용 경로 목록 (인증 없이 접근 가능)
    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/auth/sign-in",
            "/api/auth/sign-out",
            "/api/auth/csrf-token",
            "/api/auth/refresh",
            "/api/auth/reset-password",
            "/oauth2/**",
            "/login/oauth2/**",
            "/oauth-redirect",
            "/ws/**",
            "/swagger-ui/**",
            "/v3/api-docs/**",
            "/favicon.svg",
            "/assets/**",
            "/index.html",
            "/"
    );

    public JwtAuthenticationFilter(
            @Value("${mopl.jwt.jwk-set-uri:}") String jwkSetUri,
            @Value("${mopl.jwt.issuer:}") String expectedIssuer
    ) {
        this.jwtProcessor = createJwtProcessor(jwkSetUri, expectedIssuer);
    }

    private ConfigurableJWTProcessor<SecurityContext> createJwtProcessor(String jwkSetUri, String expectedIssuer) {
        if (!StringUtils.hasText(jwkSetUri) || jwkSetUri.contains("//.well-known")) {
            log.warn("Cognito JWKS URI is not configured (value: {}). RS256 JWT verification is disabled.", jwkSetUri);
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

            log.info("Initialized Cognito JWKS verification with URI: {}, issuer: {}", jwkSetUri, expectedIssuer);
            return processor;
        } catch (Exception e) {
            log.warn("Failed to initialize Cognito RemoteJWKSet for URI: {}. RS256 verification may fail.", jwkSetUri, e);
            return null;
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // 0. 외부에서 내부 동기화 경로 직접 접근 차단
        if (pathMatcher.match(INTERNAL_PATH_PATTERN, path)) {
            log.warn("Blocked external access to internal path: {} {}", request.getMethod(), path);
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
            return exchange.getResponse().setComplete();
        }

        // 1. 퍼블릭 경로 체크
        boolean isPublicPath = isPublicPath(path, request.getMethod().name());

        // 2. 토큰 추출 (Authorization 헤더, SSE/WS 쿼리파라미터, 쿠키)
        String token = resolveToken(request);

        if (StringUtils.hasText(token)) {
            try {
                SignedJWT signedJWT = SignedJWT.parse(token);
                JWSAlgorithm algorithm = signedJWT.getHeader().getAlgorithm();

                if (!JWSAlgorithm.RS256.equals(algorithm)) {
                    log.warn("Disallowed JWT algorithm detected: {} for path {}", algorithm, path);
                } else if (jwtProcessor == null) {
                    log.warn("RS256 token received but Cognito JWKS processor is not configured for path {}", path);
                } else {
                    JWTClaimsSet claimsSet = jwtProcessor.process(signedJWT, null);
                    Date expiration = claimsSet.getExpirationTime();

                    if (expiration != null && expiration.after(new Date())) {
                        String userId = claimsSet.getSubject();
                        String role = extractRole(claimsSet);
                        log.debug("Cognito JWT verification success for path {}. UserId: {}, Role: {}", path, userId, role);

                        ServerHttpRequest.Builder requestBuilder = request.mutate()
                                .header("X-User-Id", userId)
                                .header("X-User-Role", role);

                        return chain.filter(exchange.mutate().request(requestBuilder.build()).build());
                    } else {
                        log.warn("JWT token expired for path {}", path);
                    }
                }
            } catch (Exception e) {
                log.warn("Cognito JWT verification error for path {}: {}", path, e.getMessage());
            }
        } else {
            log.debug("No JWT token found for path {}", path);
        }

        // 토큰이 없거나 유효하지 않은 경우
        if (isPublicPath) {
            return chain.filter(exchange);
        }

        // 보호된 경로인데 토큰이 유효하지 않으면 401 반환
        log.warn("Unauthorized request blocked by Gateway: {} {}", request.getMethod(), path);
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        return exchange.getResponse().setComplete();
    }

    private String extractRole(JWTClaimsSet claimsSet) {
        try {
            Object groupsClaim = claimsSet.getClaim("cognito:groups");
            if (groupsClaim instanceof List<?> groups) {
                for (Object group : groups) {
                    if (group == null) continue;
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

    private boolean isPublicPath(String path, String method) {
        if ("POST".equalsIgnoreCase(method) && "/api/users".equals(path)) {
            return true; // 회원가입
        }

        return PUBLIC_PATHS.stream()
                .anyMatch(pattern -> pathMatcher.match(pattern, path));
    }

    private String resolveToken(ServerHttpRequest request) {
        // Authorization Header
        String bearerToken = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }

        // Query Parameter ?token=... or ?access_token=... (EventSource SSE / SockJS 호환)
        List<String> tokenKeys = List.of("token", "access_token", "accessToken");
        for (String key : tokenKeys) {
            String queryToken = request.getQueryParams().getFirst(key);
            if (StringUtils.hasText(queryToken)) {
                if (queryToken.startsWith("Bearer ")) {
                    return queryToken.substring(7);
                }
                return queryToken;
            }
        }

        // Cookie에서 access_token / accessToken / token 추출 (SockJS / Browser Request 호환)
        for (String key : tokenKeys) {
            org.springframework.http.HttpCookie cookie = request.getCookies().getFirst(key);
            if (cookie != null && StringUtils.hasText(cookie.getValue())) {
                String val = cookie.getValue();
                if (val.startsWith("Bearer ")) {
                    return val.substring(7);
                }
                return val;
            }
        }

        return null;
    }

    @Override
    public int getOrder() {
        return -1; // 최우선 필터 순서
    }
}
