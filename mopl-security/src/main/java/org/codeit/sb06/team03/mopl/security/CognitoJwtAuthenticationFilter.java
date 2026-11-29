package org.codeit.sb06.team03.mopl.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class CognitoJwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String USER_ROLE_HEADER = "X-User-Role";
    private static final List<String> TOKEN_PARAM_KEYS = List.of("token", "access_token", "accessToken");

    private final CognitoJwtVerifier cognitoJwtVerifier;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String token = resolveToken(request);
        Optional<VerifiedJwtUser> verifiedUser = cognitoJwtVerifier.verify(token);

        if (verifiedUser.isPresent()) {
            VerifiedJwtUser user = verifiedUser.get();
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(
                            user.userId(),
                            null,
                            List.of(new SimpleGrantedAuthority(user.role()))
                    );
            SecurityContextHolder.getContext().setAuthentication(authentication);
            filterChain.doFilter(new VerifiedUserHeaderRequestWrapper(request, user), response);
            return;
        }

        SecurityContextHolder.clearContext();
        // Zero-Trust: strip spoofed X-User-Id / X-User-Role headers when JWT is absent or invalid
        filterChain.doFilter(new VerifiedUserHeaderRequestWrapper(request, null), response);
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }

        for (String key : TOKEN_PARAM_KEYS) {
            String queryToken = request.getParameter(key);
            if (StringUtils.hasText(queryToken)) {
                return queryToken;
            }
        }

        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (String key : TOKEN_PARAM_KEYS) {
                for (Cookie cookie : cookies) {
                    if (key.equals(cookie.getName()) && StringUtils.hasText(cookie.getValue())) {
                        return cookie.getValue();
                    }
                }
            }
        }

        return null;
    }

    private static class VerifiedUserHeaderRequestWrapper extends HttpServletRequestWrapper {

        private final VerifiedJwtUser verifiedUser;

        VerifiedUserHeaderRequestWrapper(HttpServletRequest request, VerifiedJwtUser verifiedUser) {
            super(request);
            this.verifiedUser = verifiedUser;
        }

        @Override
        public String getHeader(String name) {
            if (USER_ID_HEADER.equalsIgnoreCase(name)) {
                return verifiedUser != null ? verifiedUser.userId().toString() : null;
            }
            if (USER_ROLE_HEADER.equalsIgnoreCase(name)) {
                return verifiedUser != null ? verifiedUser.role() : null;
            }
            return super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            if (USER_ID_HEADER.equalsIgnoreCase(name)) {
                return verifiedUser != null
                        ? Collections.enumeration(List.of(verifiedUser.userId().toString()))
                        : Collections.emptyEnumeration();
            }
            if (USER_ROLE_HEADER.equalsIgnoreCase(name)) {
                return verifiedUser != null
                        ? Collections.enumeration(List.of(verifiedUser.role()))
                        : Collections.emptyEnumeration();
            }
            return super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            Set<String> names = new LinkedHashSet<>();
            Enumeration<String> original = super.getHeaderNames();
            if (original != null) {
                while (original.hasMoreElements()) {
                    String headerName = original.nextElement();
                    if (!USER_ID_HEADER.equalsIgnoreCase(headerName) && !USER_ROLE_HEADER.equalsIgnoreCase(headerName)) {
                        names.add(headerName);
                    }
                }
            }
            if (verifiedUser != null) {
                names.add(USER_ID_HEADER);
                names.add(USER_ROLE_HEADER);
            }
            return Collections.enumeration(names);
        }
    }
}
