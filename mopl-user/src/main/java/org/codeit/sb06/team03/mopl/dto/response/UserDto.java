package org.codeit.sb06.team03.mopl.dto.response;

import org.codeit.sb06.team03.mopl.entity.User;

import java.time.Instant;
import java.util.UUID;

public record UserDto(
        UUID id,
        Instant createdAt,
        String email,
        String name,
        String profileImageUrl,
        String role,
        Boolean locked
) {
    public static UserDto from(User user, String profileImageUrl) {
        return new UserDto(
                user.getId(),
                user.getCreatedAt(),
                user.getEmail(),
                user.getName(),
                profileImageUrl,
                user.getRole().name(),
                user.isLocked()
        );
    }
}
