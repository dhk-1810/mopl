package org.codeit.sb06.team03.mopl.interceptor;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.config.UserIdHandshakeInterceptor;
import org.codeit.sb06.team03.mopl.security.CognitoJwtVerifier;
import org.codeit.sb06.team03.mopl.security.VerifiedJwtUser;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.security.Principal;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class StompAuthInboundInterceptor implements ChannelInterceptor {

    private final CognitoJwtVerifier cognitoJwtVerifier;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT || command == StompCommand.SEND || command == StompCommand.SUBSCRIBE) {
            if (accessor.getUser() == null) {
                String userId = resolveVerifiedUserId(accessor);
                if (StringUtils.hasText(userId)) {
                    final String finalUserId = userId;
                    accessor.setUser((Principal) () -> finalUserId);
                    Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
                    if (sessionAttributes != null) {
                        sessionAttributes.put(UserIdHandshakeInterceptor.USER_ID_ATTR, finalUserId);
                    }
                    log.debug("STOMP authenticated via verified JWT: userId={} for command={}", finalUserId, command);
                } else {
                    log.warn("Rejected unauthenticated STOMP command={} without valid Cognito JWT", command);
                    throw new MessageDeliveryException("Unauthorized: valid Cognito JWT required");
                }
            }
        }

        return message;
    }

    private String resolveVerifiedUserId(StompHeaderAccessor accessor) {
        // 1. Handshake 단계에서 이미 CognitoJwtVerifier로 검증된 세션 속성
        Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
        if (sessionAttributes != null) {
            Object attr = sessionAttributes.get(UserIdHandshakeInterceptor.USER_ID_ATTR);
            if (attr instanceof String userId && StringUtils.hasText(userId)) {
                return userId;
            }
        }

        // 2. STOMP Native Header에서 JWT 추출 후 RS256 JWKS 서명 검증
        String token = firstNonBlank(
                accessor.getFirstNativeHeader("Authorization"),
                accessor.getFirstNativeHeader("authorization"),
                accessor.getFirstNativeHeader("passcode"),
                accessor.getFirstNativeHeader("token"),
                accessor.getFirstNativeHeader("access_token")
        );
        Optional<VerifiedJwtUser> verified = cognitoJwtVerifier.verify(token);
        return verified.map(user -> user.userId().toString()).orElse(null);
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
