package org.codeit.sb06.team03.mopl.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record FollowRequest(
                @Schema(description = "팔로우 대상 사용자 ID", format = "uuid") @NotNull UUID followeeId) {
}
