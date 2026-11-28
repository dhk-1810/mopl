package org.codeit.sb06.team03.mopl.controller;

import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.dto.request.*;
import org.codeit.sb06.team03.mopl.dto.response.CursorResponseUserDto;
import org.codeit.sb06.team03.mopl.dto.response.UserDto;
import org.codeit.sb06.team03.mopl.service.UserService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RequiredArgsConstructor
@RestController
public class UserController implements UserApi {

    private final UserService userService;

    @Value("${mopl.internal-secret:mopl-internal-sync-secret}")
    private String internalSecret;

    @PostMapping("/api/users/internal/oauth-sync")
    public ResponseEntity<UserDto> syncOAuthUser(
            @RequestHeader(value = "X-Internal-Secret", required = false) String requestSecret,
            @Valid @RequestBody OAuthUserSyncRequest request
    ) {
        if (StringUtils.hasText(internalSecret) && !internalSecret.equals(requestSecret)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        UserDto response = userService.syncOAuthUser(request);
        return ResponseEntity.ok(response);
    }

    @Override
    @PostMapping("/api/users")
    public ResponseEntity<UserDto> postUsers(@RequestBody UserCreateRequest request) {
        UserDto response = userService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Override
    @PostMapping("/api/auth/reset-password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        userService.resetPassword(request);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @Override
    @PatchMapping("/api/users/{userId}/password")
    public ResponseEntity<Void> updatePassword(@PathVariable UUID userId, @Valid @RequestBody PasswordUpdateRequest request) {
        userService.updatePassword(userId, request);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @Override
    @PatchMapping("/api/users/{userId}/role")
    @RolesAllowed("ADMIN")
    public ResponseEntity<Void> patchUsersRole(
            @PathVariable(name = "userId") UUID userId,
            @RequestBody UserRoleUpdateRequest request
    ) {
        userService.assignRole(userId, request);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @Override
    @PatchMapping("/api/users/{userId}/locked")
    @RolesAllowed("ADMIN")
    public ResponseEntity<Void> patchUsersLockStatus(
            @PathVariable(name = "userId") UUID userId,
            @RequestBody UserLockUpdateRequest request
    ) {
        userService.updateLocked(userId, request);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @Override
    @GetMapping("/api/users")
    @RolesAllowed("ADMIN")
    public ResponseEntity<CursorResponseUserDto> getUsers(@ModelAttribute CursorRequestUserDto request) {
        CursorResponseUserDto response = userService.getUsers(request);
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    @Override
    @GetMapping("/api/users/{userId}")
    public ResponseEntity<UserDto> getUserById(@PathVariable UUID userId) {
        UserDto response = userService.getUserDto(userId);
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    @Override
    @PatchMapping(value = "/api/users/{userId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UserDto> patchProfile(
            @PathVariable UUID userId,
            @RequestPart UserUpdateRequest request,
            @Nullable @RequestPart(required = false) MultipartFile image
    ) {
        UserDto response = userService.updateProfile(userId, request, image);
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }
}
