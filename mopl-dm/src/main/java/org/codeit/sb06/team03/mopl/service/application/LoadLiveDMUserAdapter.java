package org.codeit.sb06.team03.mopl.service.application;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.service.cqrs.UserReplicaQueryService;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.service.ImageReplicaQueryService;
import org.codeit.sb06.team03.mopl.dto.UserSummary;
import org.springframework.stereotype.Component;

import java.util.UUID;

@RequiredArgsConstructor
@Component
public class LoadLiveDMUserAdapter {

    private final UserReplicaQueryService userReplicaQueryService;
    private final ImageReplicaQueryService imageQueryService;

    public UserSummary findByUserId(UUID userId) {
        UserReplica profile = userReplicaQueryService.getProfile(userId);
        String name = "Unknown User";
        String imageKey = null;
        if (profile != null) {
            name = profile.getName();
            imageKey = profile.getProfileImageKey();
        }
        String url = imageQueryService.getPresignedUrl(imageKey);
        return new UserSummary(userId, name, url);
    }
}
