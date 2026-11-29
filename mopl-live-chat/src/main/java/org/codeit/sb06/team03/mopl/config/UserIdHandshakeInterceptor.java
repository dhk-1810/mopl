package org.codeit.sb06.team03.mopl.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.security.CognitoJwtVerifier;
import org.codeit.sb06.team03.mopl.security.VerifiedJwtUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * WebSocket Upgrade HTTP 요청에서 Cognito JWT를 RS256 JWKS로 직접 검증하고
 * 검증된 userId(sub)만 WebSocket 세션 attributes에 저장한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserIdHandshakeInterceptor implements HandshakeInterceptor {

    public static final String USER_ID_ATTR = "X-User-Id";
    private static final List<String> TOKEN_KEYS = List.of("token", "access_token", "accessToken");

    private final CognitoJwtVerifier cognitoJwtVerifier;

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes
    ) {
        String token = resolveToken(request);
        Optional<VerifiedJwtUser> verified = cognitoJwtVerifier.verify(token);

        if (verified.isPresent()) {
            String userId = verified.get().userId().toString();
            attributes.put(USER_ID_ATTR, userId);
            log.debug("WebSocket handshake verified JWT userId: {}", userId);
        } else {
            log.debug("WebSocket handshake: no valid JWT in upgrade request (STOMP CONNECT will verify)");
        }
        return true;
    }

    private String resolveToken(ServerHttpRequest request) {
        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(authHeader) && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }

        try {
            MultiValueMap<String, String> queryParams = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams();
            for (String key : TOKEN_KEYS) {
                String value = queryParams.getFirst(key);
                if (StringUtils.hasText(value)) {
                    return value;
                }
            }
        } catch (Exception e) {
            log.debug("Error parsing query params during handshake: {}", e.getMessage());
        }

        List<String> cookieHeaders = request.getHeaders().get(HttpHeaders.COOKIE);
        if (cookieHeaders != null) {
            for (String header : cookieHeaders) {
                for (String part : header.split(";")) {
                    String trimmed = part.trim();
                    int idx = trimmed.indexOf('=');
                    if (idx > 0) {
                        String name = trimmed.substring(0, idx).trim();
                        String value = trimmed.substring(idx + 1).trim();
                        if (TOKEN_KEYS.contains(name) && StringUtils.hasText(value)) {
                            return value;
                        }
                    }
                }
            }
        }

        return null;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception
    ) {
        // no-op
    }
}
