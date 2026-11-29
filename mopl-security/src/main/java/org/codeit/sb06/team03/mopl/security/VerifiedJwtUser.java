package org.codeit.sb06.team03.mopl.security;

import java.util.UUID;

public record VerifiedJwtUser(
        UUID userId,
        String role
) {
}
