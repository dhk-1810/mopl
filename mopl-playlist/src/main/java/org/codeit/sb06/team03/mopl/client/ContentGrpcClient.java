package org.codeit.sb06.team03.mopl.client;

import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.codeit.sb06.team03.mopl.dto.response.ContentDto;
import org.codeit.sb06.team03.mopl.enums.ContentType;
import org.codeit.sb06.team03.mopl.grpc.content.ContentResponse;
import org.codeit.sb06.team03.mopl.grpc.content.ContentServiceGrpc;
import org.codeit.sb06.team03.mopl.grpc.content.GetContentRequest;
import org.codeit.sb06.team03.mopl.grpc.content.GetContentsRequest;
import org.codeit.sb06.team03.mopl.grpc.content.GetContentsResponse;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Component
public class ContentGrpcClient {

    @GrpcClient("content-service")
    private ContentServiceGrpc.ContentServiceBlockingStub contentServiceStub;

    public ContentDto getContentById(UUID contentId) {
        if (contentId == null) {
            return null;
        }
        try {
            GetContentRequest request = GetContentRequest.newBuilder()
                    .setContentId(contentId.toString())
                    .build();

            ContentResponse response = contentServiceStub.getContent(request);
            return toContentDto(response);
        } catch (Exception e) {
            log.warn("Failed to fetch content info via gRPC for contentId: {}, error: {}", contentId, e.getMessage());
            return null;
        }
    }

    public List<ContentDto> getContentsByIds(Collection<UUID> contentIds) {
        if (contentIds == null || contentIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> idStrings = contentIds.stream()
                .filter(Objects::nonNull)
                .map(UUID::toString)
                .distinct()
                .toList();
        if (idStrings.isEmpty()) {
            return Collections.emptyList();
        }

        try {
            GetContentsRequest request = GetContentsRequest.newBuilder()
                    .addAllContentIds(idStrings)
                    .build();

            GetContentsResponse response = contentServiceStub.getContents(request);
            return response.getContentsList().stream()
                    .map(this::toContentDto)
                    .toList();
        } catch (Exception e) {
            log.warn("Failed to batch fetch content info via gRPC for {} contentIds, error: {}", idStrings.size(), e.getMessage());
            return Collections.emptyList();
        }
    }

    private ContentDto toContentDto(ContentResponse response) {
        ContentType type = null;
        if (response.getType() != null && !response.getType().isBlank()) {
            try {
                type = ContentType.valueOf(response.getType());
            } catch (Exception ignored) {}
        }

        Set<String> tags = new HashSet<>(response.getTagsList());

        return new ContentDto(
                UUID.fromString(response.getId()),
                type,
                response.getTitle(),
                response.getDescription(),
                response.getThumbnailUrl(),
                tags,
                response.getAverageRating(),
                response.getReviewCount(),
                response.getWatcherCount()
        );
    }
}
