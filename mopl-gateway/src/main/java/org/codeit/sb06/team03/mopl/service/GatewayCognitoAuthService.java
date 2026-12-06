package org.codeit.sb06.team03.mopl.service;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.config.CognitoProperties;
import org.codeit.sb06.team03.mopl.dto.GatewayJwtDto;
import org.codeit.sb06.team03.mopl.dto.GatewayUserDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AuthFlowType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AuthenticationResultType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.GlobalSignOutRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.InitiateAuthRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.InitiateAuthResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.RevokeTokenRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class GatewayCognitoAuthService {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final Duration OAUTH_SYNC_TIMEOUT = Duration.ofSeconds(2);

    private final CognitoIdentityProviderClient cognitoClient;
    private final CognitoProperties cognitoProperties;
    private final WebClient webClient;
    private final String userServiceUrl;
    private final String internalSecret;

    public GatewayCognitoAuthService(
            CognitoIdentityProviderClient cognitoClient,
            CognitoProperties cognitoProperties,
            WebClient gatewayWebClient,
            @Value("${mopl.user-service-url:http://localhost:8081}") String userServiceUrl,
            @Value("${mopl.internal-secret:mopl-internal-sync-secret}") String internalSecret
    ) {
        this.cognitoClient = cognitoClient;
        this.cognitoProperties = cognitoProperties;
        this.webClient = gatewayWebClient;
        this.userServiceUrl = userServiceUrl;
        this.internalSecret = internalSecret;
    }

    public record CognitoAuthResult(
            GatewayJwtDto jwtDto,
            String refreshToken,
            String cognitoUsername
    ) {
    }

    public Mono<CognitoAuthResult> signIn(String username, String password) {
        return Mono.fromCallable(() -> {
            Map<String, String> authParams = new HashMap<>();
            authParams.put("USERNAME", username);
            authParams.put("PASSWORD", password);
            if (cognitoProperties.hasClientSecret()) {
                authParams.put("SECRET_HASH", calculateSecretHash(username));
            }

            InitiateAuthRequest request = InitiateAuthRequest.builder()
                    .authFlow(AuthFlowType.USER_PASSWORD_AUTH)
                    .clientId(cognitoProperties.clientId())
                    .authParameters(authParams)
                    .build();

            InitiateAuthResponse response = cognitoClient.initiateAuth(request);
            AuthenticationResultType result = response.authenticationResult();
            if (result == null || !StringUtils.hasText(result.accessToken())) {
                throw new IllegalStateException("Cognito did not return an authentication result (challenge: "
                        + response.challengeNameAsString() + ")");
            }

            return toAuthResult(result.accessToken(), result.idToken(), result.refreshToken());
        }).subscribeOn(Schedulers.boundedElastic())
                .flatMap(this::enrichUserFromUserService);
    }

    public Mono<CognitoAuthResult> refresh(String refreshToken, String cognitoUsername) {
        if (!StringUtils.hasText(refreshToken)) {
            return Mono.error(new IllegalArgumentException("Refresh token is missing"));
        }

        // client_secret이 설정되어 있는데 cognitoUsername 쿠키가 없고 Hosted UI 도메인이 있으면 OAuth2 토큰 엔드포인트로 갱신
        if (cognitoProperties.hasClientSecret()
                && !StringUtils.hasText(cognitoUsername)
                && StringUtils.hasText(cognitoProperties.domain())) {
            return refreshViaOAuthTokenEndpoint(refreshToken);
        }

        return Mono.fromCallable(() -> {
            Map<String, String> authParams = new HashMap<>();
            authParams.put("REFRESH_TOKEN", refreshToken);
            if (cognitoProperties.hasClientSecret()) {
                authParams.put("SECRET_HASH", calculateSecretHash(cognitoUsername));
            }

            InitiateAuthRequest request = InitiateAuthRequest.builder()
                    .authFlow(AuthFlowType.REFRESH_TOKEN_AUTH)
                    .clientId(cognitoProperties.clientId())
                    .authParameters(authParams)
                    .build();

            InitiateAuthResponse response = cognitoClient.initiateAuth(request);
            AuthenticationResultType result = response.authenticationResult();
            if (result == null || !StringUtils.hasText(result.accessToken())) {
                throw new IllegalStateException("Cognito refresh did not return an access token");
            }

            String effectiveRefreshToken = StringUtils.hasText(result.refreshToken())
                    ? result.refreshToken()
                    : refreshToken;

            return toAuthResult(result.accessToken(), result.idToken(), effectiveRefreshToken);
        }).subscribeOn(Schedulers.boundedElastic())
                .flatMap(this::enrichUserFromUserService);
    }

    private Mono<CognitoAuthResult> refreshViaOAuthTokenEndpoint(String refreshToken) {
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("grant_type", "refresh_token");
        formData.add("client_id", cognitoProperties.clientId());
        formData.add("refresh_token", refreshToken);

        WebClient.RequestBodySpec requestSpec = webClient.post()
                .uri(cognitoProperties.domainBaseUrl() + "/oauth2/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);

        if (cognitoProperties.hasClientSecret()) {
            requestSpec = requestSpec.header(HttpHeaders.AUTHORIZATION, buildBasicAuthHeader());
        }

        return requestSpec
                .body(BodyInserters.fromFormData(formData))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .map(body -> {
                    String accessToken = asString(body.get("access_token"));
                    String idToken = asString(body.get("id_token"));
                    String newRefreshToken = asString(body.get("refresh_token"));
                    if (!StringUtils.hasText(accessToken)) {
                        throw new IllegalStateException("Cognito OAuth2 refresh did not return an access_token");
                    }
                    return toAuthResult(
                            accessToken,
                            idToken,
                            StringUtils.hasText(newRefreshToken) ? newRefreshToken : refreshToken
                    );
                })
                .flatMap(this::enrichUserFromUserService);
    }

    public Mono<Void> signOut(String accessToken, String refreshToken) {
        return Mono.fromRunnable(() -> {
            if (StringUtils.hasText(accessToken)) {
                try {
                    cognitoClient.globalSignOut(GlobalSignOutRequest.builder()
                            .accessToken(accessToken)
                            .build());
                } catch (Exception e) {
                    log.debug("Cognito GlobalSignOut skipped or failed (token may already be expired): {}", e.getMessage());
                }
            }

            if (StringUtils.hasText(refreshToken) && StringUtils.hasText(cognitoProperties.clientId())) {
                try {
                    RevokeTokenRequest.Builder revokeBuilder = RevokeTokenRequest.builder()
                            .token(refreshToken)
                            .clientId(cognitoProperties.clientId());
                    if (cognitoProperties.hasClientSecret()) {
                        revokeBuilder.clientSecret(cognitoProperties.clientSecret());
                    }
                    cognitoClient.revokeToken(revokeBuilder.build());
                } catch (Exception e) {
                    log.debug("Cognito RevokeToken skipped or failed: {}", e.getMessage());
                }
            }
        }).subscribeOn(Schedulers.boundedElastic()).then();
    }

    public URI buildAuthorizationUri(String provider, String state) {
        String identityProvider = resolveCognitoIdentityProvider(provider);
        return UriComponentsBuilder.fromUriString(cognitoProperties.domainBaseUrl() + "/oauth2/authorize")
                .queryParam("client_id", cognitoProperties.clientId())
                .queryParam("response_type", "code")
                .queryParam("scope", "openid email profile")
                .queryParam("redirect_uri", cognitoProperties.callbackUri())
                .queryParam("identity_provider", identityProvider)
                .queryParam("state", state)
                .encode(StandardCharsets.UTF_8)
                .build()
                .toUri();
    }

    public Mono<CognitoAuthResult> exchangeAuthorizationCode(String code) {
        return exchangeAuthorizationCode(code, null);
    }

    public Mono<CognitoAuthResult> exchangeAuthorizationCode(String code, String provider) { // TODO
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("grant_type", "authorization_code");
        formData.add("client_id", cognitoProperties.clientId());
        formData.add("code", code);
        formData.add("redirect_uri", cognitoProperties.callbackUri());

        WebClient.RequestBodySpec requestSpec = webClient.post()
                .uri(cognitoProperties.domainBaseUrl() + "/oauth2/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);

        if (cognitoProperties.hasClientSecret()) {
            requestSpec = requestSpec.header(HttpHeaders.AUTHORIZATION, buildBasicAuthHeader());
        }

        return requestSpec
                .body(BodyInserters.fromFormData(formData))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .flatMap(body -> {
                    String accessToken = asString(body.get("access_token"));
                    String idToken = asString(body.get("id_token"));
                    String refreshToken = asString(body.get("refresh_token"));
                    if (!StringUtils.hasText(accessToken)) {
                        return Mono.error(new IllegalStateException("Cognito OAuth2 token exchange did not return an access_token"));
                    }
                    CognitoAuthResult authResult = toAuthResult(accessToken, idToken, refreshToken);
                    String resolvedProvider = resolveProviderForSync(provider, idToken);
                    return syncOAuthUserNonBlocking(authResult.jwtDto().userDto(), resolvedProvider)
                            .map(syncedUser -> new CognitoAuthResult(
                                    new GatewayJwtDto(syncedUser, authResult.jwtDto().accessToken()),
                                    authResult.refreshToken(),
                                    authResult.cognitoUsername()
                            ))
                            .defaultIfEmpty(authResult);
                });
    }

    private Mono<GatewayUserDto> syncOAuthUserNonBlocking(GatewayUserDto userDto, String provider) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("id", userDto.id().toString());
        payload.put("email", userDto.email());
        payload.put("name", userDto.name());
        if (StringUtils.hasText(provider)) {
            payload.put("provider", provider);
        }

        return webClient.post()
                .uri(userServiceUrl + "/api/users/internal/oauth-sync")
                .header("X-Internal-Secret", internalSecret)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(payload)
                .retrieve()
                .bodyToMono(GatewayUserDto.class)
                .timeout(OAUTH_SYNC_TIMEOUT)
                .doOnSuccess(res -> log.info("Synced OAuth user to mopl-user: id={}, email={}, provider={}",
                        userDto.id(), userDto.email(), provider))
                .onErrorResume(e -> {
                    log.warn("Non-blocking OAuth user sync to mopl-user failed (login will proceed): id={}, reason={}",
                            userDto.id(), e.getMessage());
                    return Mono.empty();
                });
    }

    private Mono<CognitoAuthResult> enrichUserFromUserService(CognitoAuthResult authResult) {
        UUID userId = authResult.jwtDto().userDto().id();
        String accessToken = authResult.jwtDto().accessToken();

        return webClient.get()
                .uri(userServiceUrl + "/api/users/{userId}", userId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .retrieve()
                .bodyToMono(GatewayUserDto.class)
                .timeout(OAUTH_SYNC_TIMEOUT)
                .map(userDto -> new CognitoAuthResult(
                        new GatewayJwtDto(userDto, accessToken),
                        authResult.refreshToken(),
                        authResult.cognitoUsername()
                ))
                .onErrorResume(e -> {
                    log.warn("Failed to fetch user profile from mopl-user (falling back to Cognito claims): id={}, reason={}",
                            userId, e.getMessage());
                    return Mono.just(authResult);
                })
                .defaultIfEmpty(authResult);
    }

    private String resolveProviderForSync(String provider, String idToken) {
        if (StringUtils.hasText(provider)) {
            return provider.trim().toUpperCase();
        }
        JWTClaimsSet idClaims = parseClaimsQuietly(idToken);
        if (idClaims == null) {
            return null;
        }
        Object identitiesClaim = idClaims.getClaim("identities");
        if (identitiesClaim instanceof List<?> identities && !identities.isEmpty()) {
            Object first = identities.get(0);
            if (first instanceof Map<?, ?> map) {
                Object providerName = map.get("providerName");
                if (providerName != null && StringUtils.hasText(providerName.toString())) {
                    return providerName.toString().trim().toUpperCase();
                }
            }
        }
        return null;
    }

    private CognitoAuthResult toAuthResult(String accessToken, String idToken, String refreshToken) {
        JWTClaimsSet idClaims = parseClaimsQuietly(idToken);
        JWTClaimsSet accessClaims = parseClaimsQuietly(accessToken);

        String sub = firstNonBlank(
                getStringClaim(idClaims, "sub"),
                getStringClaim(accessClaims, "sub")
        );
        if (!StringUtils.hasText(sub)) {
            throw new IllegalStateException("Cognito token does not contain sub claim");
        }

        String cognitoUsername = firstNonBlank(
                getStringClaim(idClaims, "cognito:username"),
                getStringClaim(accessClaims, "username"),
                sub
        );

        String email = firstNonBlank(
                getStringClaim(idClaims, "email"),
                cognitoUsername
        );

        String name = firstNonBlank(
                getStringClaim(idClaims, "name"),
                getStringClaim(idClaims, "nickname"),
                getStringClaim(idClaims, "preferred_username"),
                getStringClaim(idClaims, "given_name"),
                extractNameFromEmail(email)
        );

        String profileImageUrl = getStringClaim(idClaims, "picture");
        String role = extractRole(idClaims, accessClaims);
        Instant createdAt = extractInstant(idClaims, accessClaims);

        GatewayUserDto userDto = new GatewayUserDto(
                UUID.fromString(sub),
                createdAt,
                email,
                name,
                profileImageUrl,
                role,
                false
        );

        return new CognitoAuthResult(
                new GatewayJwtDto(userDto, accessToken),
                refreshToken,
                cognitoUsername
        );
    }

    private String resolveCognitoIdentityProvider(String provider) {
        if (!StringUtils.hasText(provider)) {
            throw new IllegalArgumentException("OAuth2 provider must not be blank");
        }
        return switch (provider.trim().toLowerCase()) {
            case "google" -> "Google";
            case "kakao" -> "Kakao";
            default -> throw new IllegalArgumentException("Unsupported OAuth2 provider: " + provider);
        };
    }

    private String calculateSecretHash(String username) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            SecretKeySpec signingKey = new SecretKeySpec(
                    cognitoProperties.clientSecret().getBytes(StandardCharsets.UTF_8),
                    HMAC_SHA256
            );
            mac.init(signingKey);
            byte[] rawHmac = mac.doFinal((username + cognitoProperties.clientId()).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(rawHmac);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to calculate Cognito SECRET_HASH", e);
        }
    }

    private String buildBasicAuthHeader() {
        String credentials = cognitoProperties.clientId() + ":" + cognitoProperties.clientSecret();
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private JWTClaimsSet parseClaimsQuietly(String token) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        try {
            return SignedJWT.parse(token).getJWTClaimsSet();
        } catch (Exception e) {
            log.warn("Failed to parse JWT claims: {}", e.getMessage());
            return null;
        }
    }

    private String extractRole(JWTClaimsSet idClaims, JWTClaimsSet accessClaims) {
        if (hasAdminGroup(idClaims) || hasAdminGroup(accessClaims)) {
            return "ADMIN";
        }
        return "USER";
    }

    private boolean hasAdminGroup(JWTClaimsSet claims) {
        if (claims == null) {
            return false;
        }
        Object groupsClaim = claims.getClaim("cognito:groups");
        if (groupsClaim instanceof List<?> groups) {
            for (Object group : groups) {
                if (group == null) continue;
                String groupName = group.toString().trim();
                if ("ADMIN".equalsIgnoreCase(groupName) || "ROLE_ADMIN".equalsIgnoreCase(groupName)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Instant extractInstant(JWTClaimsSet idClaims, JWTClaimsSet accessClaims) {
        Date authTime = getDateClaim(idClaims, "auth_time");
        if (authTime != null) {
            return authTime.toInstant();
        }
        Date iat = idClaims != null ? idClaims.getIssueTime() : null;
        if (iat == null && accessClaims != null) {
            iat = accessClaims.getIssueTime();
        }
        return iat != null ? iat.toInstant() : Instant.now();
    }

    private Date getDateClaim(JWTClaimsSet claims, String name) {
        if (claims == null) {
            return null;
        }
        try {
            return claims.getDateClaim(name);
        } catch (Exception e) {
            return null;
        }
    }

    private String getStringClaim(JWTClaimsSet claims, String name) {
        if (claims == null) {
            return null;
        }
        try {
            return claims.getStringClaim(name);
        } catch (Exception e) {
            Object raw = claims.getClaim(name);
            return raw != null ? raw.toString() : null;
        }
    }

    private String extractNameFromEmail(String email) {
        if (!StringUtils.hasText(email)) {
            return "User";
        }
        int atIndex = email.indexOf('@');
        return atIndex > 0 ? email.substring(0, atIndex) : email;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return null;
    }

    private String asString(Object value) {
        return value != null ? value.toString() : null;
    }
}
