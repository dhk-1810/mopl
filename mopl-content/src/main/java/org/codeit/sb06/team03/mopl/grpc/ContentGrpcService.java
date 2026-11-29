package org.codeit.sb06.team03.mopl.grpc;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import org.codeit.sb06.team03.mopl.entity.ContentReadModel;
import org.codeit.sb06.team03.mopl.grpc.content.*;
import org.codeit.sb06.team03.mopl.dto.request.ContentCreateInternalRequest;
import org.codeit.sb06.team03.mopl.enums.ContentType;
import org.codeit.sb06.team03.mopl.service.application.ContentCommandService;
import org.codeit.sb06.team03.mopl.service.application.ContentQueryService;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@GrpcService
@RequiredArgsConstructor
public class ContentGrpcService extends ContentServiceGrpc.ContentServiceImplBase {

    private final ContentQueryService contentQueryService;
    private final ContentCommandService contentCommandService;

    @Override
    @Transactional(value = "contentTransactionManager", readOnly = true)
    public void getContent(GetContentRequest request, StreamObserver<ContentResponse> responseObserver) {
        try {
            UUID contentId = UUID.fromString(request.getContentId());
            ContentReadModel content = contentQueryService.get(contentId);

            responseObserver.onNext(toContentResponse(content));
            responseObserver.onCompleted();
        } catch (IllegalArgumentException e) {
            log.warn("Invalid contentId format: {}", request.getContentId());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("Invalid contentId format").asRuntimeException());
        } catch (Exception e) {
            log.warn("Failed to get content for id: {}, error: {}", request.getContentId(), e.getMessage());
            responseObserver.onError(Status.NOT_FOUND.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    @Override
    @Transactional(value = "contentTransactionManager", readOnly = true)
    public void getContents(GetContentsRequest request, StreamObserver<GetContentsResponse> responseObserver) {
        try {
            Set<UUID> contentIds = new HashSet<>();
            for (String rawId : request.getContentIdsList()) {
                if (rawId != null && !rawId.isBlank()) {
                    contentIds.add(UUID.fromString(rawId));
                }
            }

            GetContentsResponse.Builder responseBuilder = GetContentsResponse.newBuilder();
            if (!contentIds.isEmpty()) {
                List<ContentReadModel> contents = contentQueryService.getByIds(contentIds);
                for (ContentReadModel content : contents) {
                    responseBuilder.addContents(toContentResponse(content));
                }
            }

            responseObserver.onNext(responseBuilder.build());
            responseObserver.onCompleted();
        } catch (IllegalArgumentException e) {
            log.warn("Invalid contentId format in getContents: {}", e.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("Invalid contentId format").asRuntimeException());
        } catch (Exception e) {
            log.error("Failed to get contents via gRPC: {}", e.getMessage(), e);
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    private ContentResponse toContentResponse(ContentReadModel content) {
        ContentResponse.Builder builder = ContentResponse.newBuilder()
                .setId(content.id().toString())
                .setType(content.type() != null ? content.type().name() : "")
                .setTitle(content.title() != null ? content.title() : "")
                .setDescription(content.description() != null ? content.description() : "")
                .setThumbnailUrl(content.thumbnailKey() != null ? content.thumbnailKey() : "")
                .setAverageRating(content.averageRating())
                .setReviewCount(content.reviewCount())
                .setWatcherCount(content.watcherCount());

        if (content.tags() != null) {
            builder.addAllTags(content.tags());
        }

        return builder.build();
    }

    @Override
    @Transactional(value = "contentTransactionManager", readOnly = true)
    public void checkContentExists(
            CheckContentExistsRequest request,
            StreamObserver<CheckContentExistsResponse> responseObserver
    ) {
        try {
            org.codeit.sb06.team03.mopl.enums.ContentType type = null;
            if (request.getType() != null && !request.getType().isBlank()) {
                type = org.codeit.sb06.team03.mopl.enums.ContentType.valueOf(request.getType());
            }
            boolean exists = contentQueryService.existsByTitleAndType(request.getTitle(), type);

            CheckContentExistsResponse response =
                    CheckContentExistsResponse.newBuilder()
                            .setExists(exists)
                            .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (IllegalArgumentException e) {
            log.warn("Invalid contentType format: {}", request.getType());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("Invalid contentType: " + request.getType()).asRuntimeException());
        } catch (Exception e) {
            log.error("Failed to check content exists for title: {}, error: {}", request.getTitle(), e.getMessage());
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    @Override
    public void batchCreateContents(
            BatchCreateContentsRequest request,
            StreamObserver<BatchCreateContentsResponse> responseObserver
    ) {
        try {
            int createdCount = 0;
            for (CreateContentItem item : request.getContentsList()) {
                ContentType type = ContentType.valueOf(item.getType());
                Set<String> tags = new HashSet<>(item.getTagsList());
                ContentCreateInternalRequest createRequest = new ContentCreateInternalRequest(
                        type,
                        item.getTitle(),
                        item.getDescription(),
                        tags,
                        item.getThumbnailKey()
                );
                contentCommandService.createInternal(createRequest);
                createdCount++;
            }

            BatchCreateContentsResponse response = BatchCreateContentsResponse.newBuilder()
                    .setCreatedCount(createdCount)
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (IllegalArgumentException e) {
            log.warn("Invalid contentType format in batch create: {}", e.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        } catch (Exception e) {
            log.error("Failed to batch create contents: {}", e.getMessage(), e);
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    @Override
    public void batchUpdateWatcherCounts(
            BatchUpdateWatcherCountsRequest request,
            StreamObserver<BatchUpdateWatcherCountsResponse> responseObserver
    ) {
        try {
            Map<UUID, Long> watcherCounts = new HashMap<>();
            for (WatcherCountItem item : request.getItemsList()) {
                if (item.getContentId() != null && !item.getContentId().isBlank()) {
                    watcherCounts.put(UUID.fromString(item.getContentId()), item.getWatcherCount());
                }
            }

            int updatedCount = contentCommandService.updateWatcherCounts(watcherCounts);

            BatchUpdateWatcherCountsResponse response = BatchUpdateWatcherCountsResponse.newBuilder()
                    .setUpdatedCount(updatedCount)
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (IllegalArgumentException e) {
            log.warn("Invalid contentId format in batchUpdateWatcherCounts: {}", e.getMessage());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        } catch (Exception e) {
            log.error("Failed to batch update watcher counts: {}", e.getMessage(), e);
            responseObserver.onError(Status.INTERNAL.withDescription(e.getMessage()).asRuntimeException());
        }
    }
}
