package org.codeit.sb06.team03.mopl;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// Gateway 헤더 기반 인증만 사용하므로 Spring Security 기본 InMemory UserDetailsService 자동 설정 제외
@SpringBootApplication(exclude = {UserDetailsServiceAutoConfiguration.class})
public class UserApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserApplication.class, args);
    }
}
