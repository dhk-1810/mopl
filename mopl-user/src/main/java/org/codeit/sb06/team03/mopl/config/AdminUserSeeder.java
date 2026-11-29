package org.codeit.sb06.team03.mopl.config;

import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.service.UserService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "mopl.admin", name = "seed-enabled", havingValue = "true", matchIfMissing = true)
public class AdminUserSeeder implements ApplicationRunner {

    private final UserService userService;
    private final CognitoProperties cognitoProperties;
    private final String adminEmail;
    private final String adminName;
    private final String adminPassword;

    public AdminUserSeeder(
            UserService userService,
            CognitoProperties cognitoProperties,
            @Value("${mopl.admin.email:admin@mopl.com}") String adminEmail,
            @Value("${mopl.admin.name:admin}") String adminName,
            @Value("${mopl.admin.password:Password1!}") String adminPassword
    ) {
        this.userService = userService;
        this.cognitoProperties = cognitoProperties;
        this.adminEmail = adminEmail;
        this.adminName = adminName;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!StringUtils.hasText(cognitoProperties.userPoolId())) {
            log.warn("Skipping initial admin seed: Cognito user pool ID is not configured.");
            return;
        }
        if (!StringUtils.hasText(adminEmail) || !StringUtils.hasText(adminPassword)) {
            log.warn("Skipping initial admin seed: admin email or password is blank.");
            return;
        }

        try {
            boolean seeded = userService.seedAdminIfAbsent(adminEmail, adminName, adminPassword);
            if (seeded) {
                log.info("Seeded initial admin user: email={}, name={}", adminEmail, adminName);
            } else {
                log.debug("Initial admin user already exists: email={}", adminEmail);
            }
        } catch (Exception e) {
            log.error("Failed to seed initial admin user (email={}): {}", adminEmail, e.getMessage(), e);
        }
    }
}
