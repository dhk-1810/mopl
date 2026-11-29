package org.codeit.sb06.team03.mopl.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.config.CognitoProperties;
import org.codeit.sb06.team03.mopl.enums.Role;
import org.codeit.sb06.team03.mopl.exception.user.EmailAddressAlreadyExistsException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminAddUserToGroupRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminDeleteUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminDisableUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminEnableUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminRemoveUserFromGroupRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminSetUserPasswordRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminUpdateUserAttributesRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminUserGlobalSignOutRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ListUsersRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ListUsersResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.MessageActionType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.ResourceNotFoundException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UsernameExistsException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CognitoUserService {

    private static final String GROUP_USER = "USER";
    private static final String GROUP_ADMIN = "ADMIN";

    private final CognitoIdentityProviderClient cognitoClient;
    private final CognitoProperties cognitoProperties;

    public record CreatedCognitoUser(UUID sub, String username) {
    }

    public record SeededCognitoUser(UUID sub, String username, boolean newlyCreated) {
    }

    public SeededCognitoUser ensureAdminUser(String email, String name, String password) {
        String userPoolId = requireUserPoolId();
        String displayName = StringUtils.hasText(name) ? name : email;

        Optional<UserType> existingOpt = findCognitoUserByEmail(userPoolId, email);
        if (existingOpt.isPresent()) {
            return ensureExistingAdminGroup(userPoolId, email, existingOpt.get());
        }

        AdminCreateUserResponse createResponse;
        try {
            createResponse = cognitoClient.adminCreateUser(AdminCreateUserRequest.builder()
                    .userPoolId(userPoolId)
                    .username(email)
                    .messageAction(MessageActionType.SUPPRESS)
                    .userAttributes(
                            AttributeType.builder().name("email").value(email).build(),
                            AttributeType.builder().name("email_verified").value("true").build(),
                            AttributeType.builder().name("name").value(displayName).build()
                    )
                    .build());
        } catch (UsernameExistsException e) {
            UserType existingUser = findCognitoUserByEmail(userPoolId, email)
                    .orElseThrow(() -> new IllegalStateException("Cognito user already exists but could not be found: " + email, e));
            return ensureExistingAdminGroup(userPoolId, email, existingUser);
        }

        UserType createdUser = createResponse.user();
        String cognitoUsername = createdUser.username();
        UUID sub = extractSub(createdUser)
                .orElseThrow(() -> new IllegalStateException("Cognito created admin user without sub attribute: " + email));

        try {
            cognitoClient.adminSetUserPassword(AdminSetUserPasswordRequest.builder()
                    .userPoolId(userPoolId)
                    .username(cognitoUsername)
                    .password(password)
                    .permanent(true)
                    .build());

            addUserToGroupQuietly(userPoolId, cognitoUsername, GROUP_ADMIN);

            log.info("Successfully created Cognito admin user: email={}, sub={}, username={}", email, sub, cognitoUsername);
            return new SeededCognitoUser(sub, cognitoUsername, true);
        } catch (Exception e) {
            log.error("Failed to finalize Cognito admin user setup for {}; rolling back Cognito user: {}", email, e.getMessage());
            deleteUserByUsername(cognitoUsername);
            throw e;
        }
    }

    private SeededCognitoUser ensureExistingAdminGroup(String userPoolId, String email, UserType existingUser) {
        String cognitoUsername = existingUser.username();
        UUID sub = extractSub(existingUser)
                .orElseThrow(() -> new IllegalStateException("Existing Cognito user without sub attribute: " + email));
        addUserToGroupQuietly(userPoolId, cognitoUsername, GROUP_ADMIN);
        removeUserFromGroupQuietly(userPoolId, cognitoUsername, GROUP_USER);
        log.info("Reused existing Cognito user for admin seed: email={}, sub={}, username={}", email, sub, cognitoUsername);
        return new SeededCognitoUser(sub, cognitoUsername, false);
    }

    private Optional<UserType> findCognitoUserByEmail(String userPoolId, String email) {
        ListUsersResponse response = cognitoClient.listUsers(ListUsersRequest.builder()
                .userPoolId(userPoolId)
                .filter("email = \"" + email + "\"")
                .limit(1)
                .build());

        List<UserType> users = response.users();
        if (users == null || users.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(users.get(0));
    }

    public CreatedCognitoUser createUser(String email, String name, String password) {
        String userPoolId = requireUserPoolId();
        String displayName = StringUtils.hasText(name) ? name : email;

        AdminCreateUserResponse createResponse;
        try {
            createResponse = cognitoClient.adminCreateUser(AdminCreateUserRequest.builder()
                    .userPoolId(userPoolId)
                    .username(email)
                    .messageAction(MessageActionType.SUPPRESS)
                    .userAttributes(
                            AttributeType.builder().name("email").value(email).build(),
                            AttributeType.builder().name("email_verified").value("true").build(),
                            AttributeType.builder().name("name").value(displayName).build()
                    )
                    .build());
        } catch (UsernameExistsException e) {
            throw new EmailAddressAlreadyExistsException(email);
        }

        UserType createdUser = createResponse.user();
        String cognitoUsername = createdUser.username();
        UUID sub = extractSub(createdUser)
                .orElseThrow(() -> new IllegalStateException("Cognito created user without sub attribute: " + email));

        try {
            cognitoClient.adminSetUserPassword(AdminSetUserPasswordRequest.builder()
                    .userPoolId(userPoolId)
                    .username(cognitoUsername)
                    .password(password)
                    .permanent(true)
                    .build());

            addUserToGroupQuietly(userPoolId, cognitoUsername, GROUP_USER);

            log.info("Successfully created Cognito user: email={}, sub={}, username={}", email, sub, cognitoUsername);
            return new CreatedCognitoUser(sub, cognitoUsername);
        } catch (Exception e) {
            log.error("Failed to finalize Cognito user setup for {}; rolling back Cognito user: {}", email, e.getMessage());
            deleteUserByUsername(cognitoUsername);
            throw e;
        }
    }

    public void deleteUserByUsername(String cognitoUsername) {
        if (!StringUtils.hasText(cognitoUsername) || !StringUtils.hasText(cognitoProperties.userPoolId())) {
            return;
        }
        try {
            cognitoClient.adminDeleteUser(AdminDeleteUserRequest.builder()
                    .userPoolId(cognitoProperties.userPoolId())
                    .username(cognitoUsername)
                    .build());
            log.info("Deleted Cognito user during rollback: username={}", cognitoUsername);
        } catch (Exception e) {
            log.error("Failed to delete Cognito user {}: {}", cognitoUsername, e.getMessage(), e);
        }
    }

    public void updatePassword(UUID userId, String newPassword) {
        String userPoolId = requireUserPoolId();
        String cognitoUsername = findCognitoUsernameBySub(userPoolId, userId)
                .orElseThrow(() -> new IllegalStateException("Cognito user not found for sub: " + userId));

        cognitoClient.adminSetUserPassword(AdminSetUserPasswordRequest.builder()
                .userPoolId(userPoolId)
                .username(cognitoUsername)
                .password(newPassword)
                .permanent(true)
                .build());

        log.info("Successfully updated Cognito password for userId={}", userId);
    }

    public void updateRole(UUID userId, Role role) {
        String userPoolId = requireUserPoolId();
        Optional<String> usernameOpt = findCognitoUsernameBySub(userPoolId, userId);
        if (usernameOpt.isEmpty()) {
            log.warn("Cognito user not found for role sync: userId={}", userId);
            return;
        }

        String cognitoUsername = usernameOpt.get();
        if (role == Role.ADMIN) {
            addUserToGroupQuietly(userPoolId, cognitoUsername, GROUP_ADMIN);
            removeUserFromGroupQuietly(userPoolId, cognitoUsername, GROUP_USER);
        } else {
            addUserToGroupQuietly(userPoolId, cognitoUsername, GROUP_USER);
            removeUserFromGroupQuietly(userPoolId, cognitoUsername, GROUP_ADMIN);
        }
        log.info("Synced Cognito role for userId={} -> {}", userId, role);
    }

    public void updateLocked(UUID userId, boolean locked) {
        String userPoolId = requireUserPoolId();
        Optional<String> usernameOpt = findCognitoUsernameBySub(userPoolId, userId);
        if (usernameOpt.isEmpty()) {
            log.warn("Cognito user not found for lock status sync: userId={}", userId);
            return;
        }

        String cognitoUsername = usernameOpt.get();
        if (locked) {
            cognitoClient.adminDisableUser(AdminDisableUserRequest.builder()
                    .userPoolId(userPoolId)
                    .username(cognitoUsername)
                    .build());
            try {
                cognitoClient.adminUserGlobalSignOut(AdminUserGlobalSignOutRequest.builder()
                        .userPoolId(userPoolId)
                        .username(cognitoUsername)
                        .build());
            } catch (Exception e) {
                log.warn("Cognito AdminUserGlobalSignOut failed for userId={}: {}", userId, e.getMessage());
            }
        } else {
            cognitoClient.adminEnableUser(AdminEnableUserRequest.builder()
                    .userPoolId(userPoolId)
                    .username(cognitoUsername)
                    .build());
        }
        log.info("Synced Cognito lock status for userId={} -> locked={}", userId, locked);
    }

    public void updateUserName(UUID userId, String name) {
        if (!StringUtils.hasText(name) || !StringUtils.hasText(cognitoProperties.userPoolId())) {
            return;
        }
        String userPoolId = cognitoProperties.userPoolId();
        try {
            Optional<String> usernameOpt = findCognitoUsernameBySub(userPoolId, userId);
            if (usernameOpt.isEmpty()) {
                return;
            }
            cognitoClient.adminUpdateUserAttributes(AdminUpdateUserAttributesRequest.builder()
                    .userPoolId(userPoolId)
                    .username(usernameOpt.get())
                    .userAttributes(AttributeType.builder().name("name").value(name).build())
                    .build());
        } catch (Exception e) {
            log.warn("Best-effort Cognito name attribute sync skipped for userId={}: {}", userId, e.getMessage());
        }
    }

    private Optional<String> findCognitoUsernameBySub(String userPoolId, UUID userId) {
        ListUsersResponse response = cognitoClient.listUsers(ListUsersRequest.builder()
                .userPoolId(userPoolId)
                .filter("sub = \"" + userId + "\"")
                .limit(1)
                .build());

        List<UserType> users = response.users();
        if (users == null || users.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(users.get(0).username());
    }

    private Optional<UUID> extractSub(UserType user) {
        if (user == null || user.attributes() == null) {
            return Optional.empty();
        }
        return user.attributes().stream()
                .filter(attr -> "sub".equals(attr.name()) && StringUtils.hasText(attr.value()))
                .map(attr -> UUID.fromString(attr.value()))
                .findFirst();
    }

    private void addUserToGroupQuietly(String userPoolId, String cognitoUsername, String groupName) {
        try {
            cognitoClient.adminAddUserToGroup(AdminAddUserToGroupRequest.builder()
                    .userPoolId(userPoolId)
                    .username(cognitoUsername)
                    .groupName(groupName)
                    .build());
        } catch (ResourceNotFoundException e) {
            log.warn("Cognito group '{}' does not exist in user pool {}. Skipping group assignment for user {}.",
                    groupName, userPoolId, cognitoUsername);
        }
    }

    private void removeUserFromGroupQuietly(String userPoolId, String cognitoUsername, String groupName) {
        try {
            cognitoClient.adminRemoveUserFromGroup(AdminRemoveUserFromGroupRequest.builder()
                    .userPoolId(userPoolId)
                    .username(cognitoUsername)
                    .groupName(groupName)
                    .build());
        } catch (ResourceNotFoundException e) {
            log.debug("Cognito group '{}' not found when removing user {}", groupName, cognitoUsername);
        }
    }

    private String requireUserPoolId() {
        if (!StringUtils.hasText(cognitoProperties.userPoolId())) {
            throw new IllegalStateException("Cognito User Pool ID (mopl.cognito.user-pool-id) is not configured.");
        }
        return cognitoProperties.userPoolId();
    }
}
