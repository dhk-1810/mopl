package org.codeit.sb06.team03.mopl.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.config.CognitoProperties;
import org.codeit.sb06.team03.mopl.service.GatewayCognitoAuthService;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import software.amazon.awssdk.services.cognitoidentityprovider.model.CognitoIdentityProviderException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.NotAuthorizedException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.PasswordResetRequiredException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserNotConfirmedException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserNotFoundException;

import java.net.URI;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequiredArgsConstructor
public class GatewayAuthController {

    private static final String REFRESH_TOKEN_COOKIE = "REFRESH_TOKEN";
    private static final String COGNITO_USERNAME_COOKIE = "COGNITO_USERNAME";
    private static final String OAUTH2_STATE_COOKIE = "OAUTH2_STATE";
    private static final Duration OAUTH2_STATE_MAX_AGE = Duration.ofMinutes(5);

    private final GatewayCognitoAuthService authService;
    private final CognitoProperties cognitoProperties;

    @PostMapping("/api/auth/sign-in")
    public Mono<ResponseEntity<?>> signIn(ServerWebExchange exchange) {
        return exchange.getFormData()
                .flatMap(formData -> {
                    String username = firstNonBlank(
                            formData.getFirst("username"),
                            exchange.getRequest().getQueryParams().getFirst("username")
                    );
                    String password = firstNonBlank(
                            formData.getFirst("password"),
                            exchange.getRequest().getQueryParams().getFirst("password")
                    );

                    if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
                        return Mono.just(errorResponse(
                                HttpStatus.BAD_REQUEST,
                                "InvalidCredentialsException",
                                "이메일과 비밀번호를 입력해 주세요."
                        ));
                    }

                    return authService.signIn(username, password)
                            .<ResponseEntity<?>>map(result -> {
                                setAuthCookies(exchange.getResponse(), result.refreshToken(), result.cognitoUsername());
                                return ResponseEntity.ok(result.jwtDto());
                            })
                            .onErrorResume(e -> {
                                log.warn("Cognito sign-in failed for user {}: {}", username, e.getMessage());
                                return Mono.just(mapAuthException(e, "로그인에 실패했습니다."));
                            });
                });
    }

    @PostMapping("/api/auth/refresh")
    public Mono<ResponseEntity<?>> refresh(ServerWebExchange exchange) {
        String refreshToken = getCookieValue(exchange.getRequest(), REFRESH_TOKEN_COOKIE);
        String cognitoUsername = getCookieValue(exchange.getRequest(), COGNITO_USERNAME_COOKIE);

        if (!StringUtils.hasText(refreshToken)) {
            clearAuthCookies(exchange.getResponse());
            return Mono.just(errorResponse(
                    HttpStatus.UNAUTHORIZED,
                    "InvalidTokenException",
                    "리프레시 토큰이 없습니다."
            ));
        }

        return authService.refresh(refreshToken, cognitoUsername)
                .<ResponseEntity<?>>map(result -> {
                    setAuthCookies(exchange.getResponse(), result.refreshToken(), result.cognitoUsername());
                    return ResponseEntity.ok(result.jwtDto());
                })
                .onErrorResume(e -> {
                    log.warn("Cognito token refresh failed: {}", e.getMessage());
                    clearAuthCookies(exchange.getResponse());
                    return Mono.just(mapAuthException(e, "토큰 갱신에 실패했습니다."));
                });
    }

    @PostMapping("/api/auth/sign-out")
    public Mono<ResponseEntity<Void>> signOut(ServerWebExchange exchange) {
        String accessToken = extractBearerToken(exchange.getRequest());
        String refreshToken = getCookieValue(exchange.getRequest(), REFRESH_TOKEN_COOKIE);

        return authService.signOut(accessToken, refreshToken)
                .then(Mono.fromSupplier(() -> {
                    clearAuthCookies(exchange.getResponse());
                    return ResponseEntity.noContent().build();
                }));
    }

    @GetMapping("/api/auth/csrf-token")
    public Mono<ResponseEntity<Void>> getCsrfToken() {
        return Mono.just(ResponseEntity.noContent().build());
    }

    @GetMapping("/oauth2/authorization/{provider}")
    public Mono<ResponseEntity<Void>> authorizeOAuth2(
            @PathVariable String provider,
            ServerWebExchange exchange
    ) {
        try {
            String normalizedProvider = provider != null ? provider.trim().toLowerCase() : "";
            String state = UUID.randomUUID().toString();
            URI authorizationUri = authService.buildAuthorizationUri(normalizedProvider, state);

            setOAuthStateCookie(exchange.getResponse(), state, normalizedProvider, false);

            return Mono.just(ResponseEntity.status(HttpStatus.FOUND)
                    .location(authorizationUri)
                    .build());
        } catch (Exception e) {
            log.warn("Failed to initiate OAuth2 authorization for provider {}: {}", provider, e.getMessage());
            return Mono.just(redirectTo("/sign-in"));
        }
    }

    @GetMapping("/login/oauth2/code/cognito")
    public Mono<ResponseEntity<Void>> handleOAuth2Callback( // TODO
            @RequestParam(name = "code", required = false) String code,
            @RequestParam(name = "state", required = false) String state,
            @RequestParam(name = "error", required = false) String error,
            @RequestParam(name = "error_description", required = false) String errorDescription,
            ServerWebExchange exchange
    ) {
        OAuth2StateCookie stateCookie = parseOAuthStateCookie(getCookieValue(exchange.getRequest(), OAUTH2_STATE_COOKIE));
        clearCookie(exchange.getResponse(), OAUTH2_STATE_COOKIE);

        boolean stateMatches = stateCookie != null
                && StringUtils.hasText(stateCookie.state())
                && stateCookie.state().equals(state);

        if (StringUtils.hasText(error)
                && stateMatches
                && !stateCookie.retried()
                && StringUtils.hasText(stateCookie.provider())
                && isCognitoPreSignUpLinkRetryableError(errorDescription)) {
            log.info("Cognito PreSignUp account link returned first-attempt collision error; retrying OAuth2 once for provider={}",
                    stateCookie.provider());
            String retryState = UUID.randomUUID().toString();
            URI retryUri = authService.buildAuthorizationUri(stateCookie.provider(), retryState);
            setOAuthStateCookie(exchange.getResponse(), retryState, stateCookie.provider(), true);
            return Mono.just(ResponseEntity.status(HttpStatus.FOUND)
                    .location(retryUri)
                    .build());
        }

        if (StringUtils.hasText(error) || !StringUtils.hasText(code)) {
            log.warn("Cognito OAuth2 callback returned error={}, errorDescription={} or empty code", error, errorDescription);
            return Mono.just(redirectTo("/sign-in"));
        }

        if (!stateMatches) {
            log.warn("Cognito OAuth2 callback state mismatch");
            return Mono.just(redirectTo("/sign-in"));
        }

        return authService.exchangeAuthorizationCode(code, stateCookie.provider())
                .map(result -> {
                    setAuthCookies(exchange.getResponse(), result.refreshToken(), result.cognitoUsername());
                    return redirectTo(cognitoProperties.resolvedRedirectAfterLogin());
                })
                .onErrorResume(e -> {
                    log.error("Cognito OAuth2 token exchange failed: {}", e.getMessage(), e);
                    clearAuthCookies(exchange.getResponse());
                    return Mono.just(redirectTo("/sign-in"));
                });
    }

    private record OAuth2StateCookie(String state, String provider, boolean retried) {
    }

    private void setOAuthStateCookie(ServerHttpResponse response, String state, String provider, boolean retried) {
        String cookieValue = state + "|" + (provider != null ? provider : "") + "|" + (retried ? "1" : "0");
        ResponseCookie stateCookie = ResponseCookie.from(OAUTH2_STATE_COOKIE, cookieValue)
                .httpOnly(true)
                .secure(cognitoProperties.cookieSecure())
                .path("/")
                .sameSite("Lax")
                .maxAge(OAUTH2_STATE_MAX_AGE)
                .build();
        response.addCookie(stateCookie);
    }

    private OAuth2StateCookie parseOAuthStateCookie(String rawValue) {
        if (!StringUtils.hasText(rawValue)) {
            return null;
        }
        String[] parts = rawValue.split("\\|", -1);
        String state = parts[0];
        String provider = parts.length > 1 && StringUtils.hasText(parts[1]) ? parts[1] : null;
        boolean retried = parts.length > 2 && "1".equals(parts[2]);
        return new OAuth2StateCookie(state, provider, retried);
    }

    private boolean isCognitoPreSignUpLinkRetryableError(String errorDescription) {
        return StringUtils.hasText(errorDescription)
                && errorDescription.toLowerCase().contains("already found an entry for username");
    }

    private void setAuthCookies(ServerHttpResponse response, String refreshToken, String cognitoUsername) {
        Duration maxAge = Duration.ofSeconds(cognitoProperties.resolvedRefreshTokenMaxAgeSeconds());

        if (StringUtils.hasText(refreshToken)) {
            response.addCookie(ResponseCookie.from(REFRESH_TOKEN_COOKIE, refreshToken)
                    .httpOnly(true)
                    .secure(cognitoProperties.cookieSecure())
                    .path("/")
                    .sameSite("Lax")
                    .maxAge(maxAge)
                    .build());
        }

        if (StringUtils.hasText(cognitoUsername)) {
            response.addCookie(ResponseCookie.from(COGNITO_USERNAME_COOKIE, cognitoUsername)
                    .httpOnly(true)
                    .secure(cognitoProperties.cookieSecure())
                    .path("/")
                    .sameSite("Lax")
                    .maxAge(maxAge)
                    .build());
        }
    }

    private void clearAuthCookies(ServerHttpResponse response) {
        clearCookie(response, REFRESH_TOKEN_COOKIE);
        clearCookie(response, COGNITO_USERNAME_COOKIE);
    }

    private void clearCookie(ServerHttpResponse response, String name) {
        response.addCookie(ResponseCookie.from(name, "")
                .httpOnly(true)
                .secure(cognitoProperties.cookieSecure())
                .path("/")
                .sameSite("Lax")
                .maxAge(Duration.ZERO)
                .build());
    }

    private ResponseEntity<Void> redirectTo(String location) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(location))
                .build();
    }

    private String getCookieValue(ServerHttpRequest request, String cookieName) {
        HttpCookie cookie = request.getCookies().getFirst(cookieName);
        return cookie != null ? cookie.getValue() : null;
    }

    private String extractBearerToken(ServerHttpRequest request) {
        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            return header.substring(7);
        }
        return null;
    }

    private ResponseEntity<?> mapAuthException(Throwable e, String defaultMessage) {
        if (e instanceof NotAuthorizedException
                || e instanceof UserNotFoundException
                || e instanceof UserNotConfirmedException
                || e instanceof PasswordResetRequiredException
                || e instanceof IllegalArgumentException) {
            return errorResponse(HttpStatus.UNAUTHORIZED, e.getClass().getSimpleName(), defaultMessage);
        }
        if (e instanceof CognitoIdentityProviderException cognitoEx) {
            int statusCode = cognitoEx.statusCode();
            HttpStatus status = statusCode >= 400 && statusCode < 500
                    ? HttpStatus.UNAUTHORIZED
                    : HttpStatus.BAD_GATEWAY;
            return errorResponse(status, cognitoEx.getClass().getSimpleName(), defaultMessage);
        }
        return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, e.getClass().getSimpleName(), defaultMessage);
    }

    private ResponseEntity<Map<String, Object>> errorResponse(HttpStatus status, String exceptionName, String message) {
        return ResponseEntity.status(status).body(Map.of(
                "exceptionName", exceptionName,
                "message", message,
                "details", Collections.emptyList()
        ));
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return null;
    }
}
