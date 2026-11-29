package org.codeit.sb06.team03.mopl.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;

@Configuration
@EnableConfigurationProperties(MoplJwtProperties.class)
public class MoplSecurityConfiguration {

    @Bean
    public FilterRegistrationBean<CognitoJwtAuthenticationFilter> cognitoJwtFilterRegistration(
            CognitoJwtAuthenticationFilter filter
    ) {
        FilterRegistrationBean<CognitoJwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false); // Spring Security FilterChain에서만 1회 실행되도록 서블릿 자동 등록 비활성화
        return registration;
    }

    @Bean
    @ConditionalOnMissingBean
    public RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.withDefaultRolePrefix()
                .role("ADMIN")
                .implies("USER")
                .build();
    }
}
