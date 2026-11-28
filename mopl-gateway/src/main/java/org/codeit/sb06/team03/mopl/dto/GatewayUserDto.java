package org.codeit.sb06.team03.mopl.dto;

import java.time.Instant;
import java.util.UUID;

public record GatewayUserDto(
        UUID id,
        Instant createdAt,
        String email,
        String name,
        String profileImageUrl,
        String role,
        Boolean locked
) {
}
