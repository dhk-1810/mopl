package org.codeit.sb06.team03.mopl.service;

import org.codeit.sb06.team03.mopl.cache.ProfileImageCache;
import org.codeit.sb06.team03.mopl.dto.request.*;
import org.codeit.sb06.team03.mopl.dto.response.CursorResponseUserDto;
import org.codeit.sb06.team03.mopl.dto.response.UserDto;
import org.codeit.sb06.team03.mopl.entity.User;
import org.codeit.sb06.team03.mopl.enums.Role;
import org.codeit.sb06.team03.mopl.enums.SortDirection;
import org.codeit.sb06.team03.mopl.event.AccountLinkedEvent;
import org.codeit.sb06.team03.mopl.event.AccountLockUpdatedEvent;
import org.codeit.sb06.team03.mopl.event.PasswordResetEvent;
import org.codeit.sb06.team03.mopl.event.ProfileCreatedEvent;
import org.codeit.sb06.team03.mopl.event.ProfileUpdatedEvent;
import org.codeit.sb06.team03.mopl.event.RoleUpdatedEvent;
import org.codeit.sb06.team03.mopl.exception.user.*;
import org.codeit.sb06.team03.mopl.repository.UserRepository;
import org.codeit.sb06.team03.mopl.service.cqrs.ImageReplicaQueryService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class UserService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$");
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGIT = "23456789";
    private static final String SPECIAL = "!@#$%^&*";
    private static final String ALL_CHARS = UPPER + LOWER + DIGIT + SPECIAL;
    private static final int TEMP_PASSWORD_LENGTH = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final ImageCommandService imageCommandService;
    private final ImageReplicaQueryService imageQueryService;
    private final ProfileImageCache profileImageCache;
    private final CognitoUserService cognitoUserService;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;
    private final long tempPasswordTimeoutMinutes;

    public UserService(
            UserRepository userRepository,
            ImageCommandService imageCommandService,
            ImageReplicaQueryService imageQueryService,
            ProfileImageCache profileImageCache,
            CognitoUserService cognitoUserService,
            ApplicationEventPublisher eventPublisher,
            @Qualifier("userTransactionManager") PlatformTransactionManager transactionManager,
            @Value("${mopl.account.temp-password-reset-timeout-policy-in-minutes:3}") long tempPasswordTimeoutMinutes
    ) {
        this.userRepository = userRepository;
        this.imageCommandService = imageCommandService;
        this.imageQueryService = imageQueryService;
        this.profileImageCache = profileImageCache;
        this.cognitoUserService = cognitoUserService;
        this.eventPublisher = eventPublisher;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
        this.tempPasswordTimeoutMinutes = tempPasswordTimeoutMinutes;
    }

    public boolean seedAdminIfAbsent(String rawEmail, String name, String password) {
        String email = validateEmail(rawEmail);

        Boolean exists = readTx.execute(status -> userRepository.existsByEmail(email));
        if (Boolean.TRUE.equals(exists)) {
            return false;
        }

        CognitoUserService.SeededCognitoUser cognitoAdmin = cognitoUserService.ensureAdminUser(email, name, password);

        try {
            Boolean created = writeTx.execute(status -> {
                if (userRepository.existsByEmail(email)) {
                    return false;
                }
                User adminUser = User.create(cognitoAdmin.sub(), email, name);
                adminUser.updateRole(Role.ADMIN);
                userRepository.save(adminUser);
                eventPublisher.publishEvent(new ProfileCreatedEvent(adminUser.getId(), adminUser.getName(), null));
                return true;
            });
            return Boolean.TRUE.equals(created);
        } catch (Exception e) {
            if (cognitoAdmin.newlyCreated()) {
                cognitoUserService.deleteUserByUsername(cognitoAdmin.username());
            }
            throw e;
        }
    }

    public UserDto register(UserCreateRequest request) {
        String email = validateEmail(request.email());

        Boolean exists = readTx.execute(status -> userRepository.existsByEmail(email));
        if (Boolean.TRUE.equals(exists)) {
            throw new EmailAddressAlreadyExistsException(email);
        }

        CognitoUserService.CreatedCognitoUser cognitoUser = cognitoUserService.createUser(
                email,
                request.name(),
                request.password()
        );

        try {
            User savedUser = writeTx.execute(status -> {
                try {
                    User newUser = User.create(cognitoUser.sub(), email, request.name());
                    userRepository.save(newUser);
                    eventPublisher.publishEvent(new ProfileCreatedEvent(newUser.getId(), newUser.getName(), null));
                    return newUser;
                } catch (Exception e) {
                    throw new UserRegistrationFailedException(e);
                }
            });
            return UserDto.from(savedUser, null);
        } catch (Exception e) {
            cognitoUserService.deleteUserByUsername(cognitoUser.username());
            throw e;
        }
    }

    public UserDto syncOAuthUser(OAuthUserSyncRequest request) {
        String email = validateEmail(request.email());

        User user = writeTx.execute(status -> {
            Optional<User> existingOpt = userRepository.findById(request.id())
                    .or(() -> userRepository.findByEmail(email));

            if (existingOpt.isPresent()) {
                User existingUser = existingOpt.get();
                if (existingUser.linkProvider(request.provider())) {
                    userRepository.save(existingUser);
                    String normalizedProvider = request.provider().trim().toUpperCase();
                    eventPublisher.publishEvent(new AccountLinkedEvent(existingUser.getId(), normalizedProvider));
                }
                return existingUser;
            }

            User newUser = User.create(request.id(), email, request.name(), request.provider());
            userRepository.save(newUser);
            eventPublisher.publishEvent(new ProfileCreatedEvent(newUser.getId(), newUser.getName(), null));
            return newUser;
        });

        String presignedUrl = imageQueryService.getPresignedUrl(user.getImageKey());
        return UserDto.from(user, presignedUrl);
    }

    public void updatePassword(UUID userId, PasswordUpdateRequest request) {
        getById(userId);
        cognitoUserService.updatePassword(userId, request.password());
    }

    public void resetPassword(ResetPasswordRequest request) {
        String email = validateEmail(request.email());

        writeTx.executeWithoutResult(status -> {
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new EmailAddressNotFoundException(email));

            String rawTempPassword = generateTempPassword();
            Instant expiresAt = Instant.now().plus(tempPasswordTimeoutMinutes, ChronoUnit.MINUTES);

            cognitoUserService.updatePassword(user.getId(), rawTempPassword);
            eventPublisher.publishEvent(new PasswordResetEvent(user.getEmail(), rawTempPassword, expiresAt.toString()));
        });
    }

    public void assignRole(UUID userId, UserRoleUpdateRequest request) {
        if (!Role.contains(request.role())) {
            throw new InvalidRoleException(request.role());
        }
        Role role = Role.valueOf(request.role());

        writeTx.executeWithoutResult(status -> {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new UserNotFoundException(userId));
            if (user.updateRole(role)) {
                userRepository.save(user);
                eventPublisher.publishEvent(new RoleUpdatedEvent(user.getId(), role));
            }
        });

        cognitoUserService.updateRole(userId, role);
    }

    public void updateLocked(UUID userId, UserLockUpdateRequest request) {
        writeTx.executeWithoutResult(status -> {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new UserNotFoundException(userId));
            if (user.updateLocked(request.locked())) {
                userRepository.save(user);
                eventPublisher.publishEvent(new AccountLockUpdatedEvent(user.getId(), request.locked()));
            }
        });

        cognitoUserService.updateLocked(userId, request.locked());
    }

    public UserDto updateProfile(UUID userId, UserUpdateRequest request, @Nullable MultipartFile image) {
        String imageKey = (image != null && !image.isEmpty())
                ? imageCommandService.register(userId, image)
                : null;

        User updatedUser = writeTx.execute(status -> {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new UserNotFoundException(userId));
            user.updateProfile(request.name(), imageKey);
            userRepository.save(user);
            eventPublisher.publishEvent(new ProfileUpdatedEvent(user.getId(), user.getName(), user.getImageKey()));
            return user;
        });

        profileImageCache.evictProfileImageUrl(userId);
        cognitoUserService.updateUserName(userId, request.name());
        String presignedUrl = imageQueryService.getPresignedUrl(updatedUser.getImageKey());
        return UserDto.from(updatedUser, presignedUrl);
    }

    public CursorResponseUserDto getUsers(CursorRequestUserDto request) {
        int limit = request.limit();

        record PageData(List<User> users, Long totalCount) {}
        PageData pageData = readTx.execute(status -> new PageData(
                userRepository.findAllUsers(request),
                userRepository.count(request)
        ));

        List<User> fetchedUsers = pageData.users();
        boolean hasNext = fetchedUsers.size() > limit;
        List<User> pageUsers = hasNext ? fetchedUsers.subList(0, limit) : fetchedUsers;

        List<String> imageKeys = pageUsers.stream()
                .map(User::getImageKey)
                .filter(Objects::nonNull)
                .toList();
        Map<String, String> urls = imageQueryService.getPresignedUrls(imageKeys);

        List<UserDto> userDtos = pageUsers.stream()
                .map(user -> UserDto.from(user, urls.get(user.getImageKey())))
                .toList();

        String nextCursor = null;
        String nextIdAfter = null;
        if (hasNext && !pageUsers.isEmpty()) {
            User lastItem = pageUsers.getLast();
            nextCursor = switch (request.sortBy()) {
                case "name" -> lastItem.getName();
                case "email" -> lastItem.getEmail();
                case "createdAt" -> lastItem.getCreatedAt().toString();
                case "isLocked" -> String.valueOf(lastItem.isLocked());
                default -> lastItem.getRole().name();
            };
            nextIdAfter = lastItem.getId().toString();
        }

        return new CursorResponseUserDto(
                userDtos,
                nextCursor,
                nextIdAfter,
                hasNext,
                pageData.totalCount(),
                request.sortBy(),
                SortDirection.parse(request.sortDirection())
        );
    }

    public UserDto getUserDto(UUID userId) {
        User user = getById(userId);
        String presignedUrl = imageQueryService.getPresignedUrl(user.getImageKey());
        return UserDto.from(user, presignedUrl);
    }

    public User getById(UUID userId) {
        return readTx.execute(status -> userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId)));
    }

    public List<User> getByIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyList();
        }
        return readTx.execute(status -> userRepository.findAllById(userIds));
    }

    private String validateEmail(String email) {
        if (email == null || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new InvalidEmailAddressException(String.valueOf(email));
        }
        return email;
    }

    private String generateTempPassword() {
        List<Character> chars = new ArrayList<>(TEMP_PASSWORD_LENGTH);
        chars.add(UPPER.charAt(RANDOM.nextInt(UPPER.length())));
        chars.add(LOWER.charAt(RANDOM.nextInt(LOWER.length())));
        chars.add(DIGIT.charAt(RANDOM.nextInt(DIGIT.length())));
        chars.add(SPECIAL.charAt(RANDOM.nextInt(SPECIAL.length())));
        for (int i = 4; i < TEMP_PASSWORD_LENGTH; i++) {
            chars.add(ALL_CHARS.charAt(RANDOM.nextInt(ALL_CHARS.length())));
        }
        Collections.shuffle(chars, RANDOM);
        StringBuilder sb = new StringBuilder(TEMP_PASSWORD_LENGTH);
        for (char c : chars) {
            sb.append(c);
        }
        return sb.toString();
    }
}
