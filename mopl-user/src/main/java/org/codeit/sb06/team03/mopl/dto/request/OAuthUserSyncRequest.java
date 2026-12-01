package org.codeit.sb06.team03.mopl.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.lang.Nullable;

import java.util.UUID;

public record OAuthUserSyncRequest(
        @NotNull
        UUID id,

        @NotBlank
        @Email
        String email,

        @NotBlank
        String name,

        @Nullable
        String provider
) {
}
