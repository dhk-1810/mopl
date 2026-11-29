package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.ContentGrpcClient;
import org.codeit.sb06.team03.mopl.dto.response.ContentDto;
import org.codeit.sb06.team03.mopl.entity.cqrs.ContentReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.ContentReplicaRepository;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
public class ContentReplicaQueryService {

    private final ContentReplicaRepository contentReplicaRepository;
    private final ContentGrpcClient contentGrpcClient;
    private final ContentReplicaWriter contentReplicaWriter;

    public List<ContentReplica> getContents(Collection<UUID> contentIds) {
        if (contentIds == null || contentIds.isEmpty()) {
            return Collections.emptyList();
        }
        Map<UUID, ContentReplica> existingMap = contentReplicaRepository.findAllById(contentIds).stream()
                .collect(Collectors.toMap(ContentReplica::getId, Function.identity(), (a, b) -> a));

        Set<UUID> missingIds = new LinkedHashSet<>();
        for (UUID contentId : contentIds) {
            if (contentId != null && !existingMap.containsKey(contentId)) {
                missingIds.add(contentId);
            }
        }

        if (!missingIds.isEmpty()) {
            for (ContentReplica fetched : fetchAndSaveContents(missingIds)) {
                existingMap.put(fetched.getId(), fetched);
            }
        }

        List<ContentReplica> result = new ArrayList<>();
        for (UUID contentId : contentIds) {
            ContentReplica replica = existingMap.get(contentId);
            if (replica != null) {
                result.add(replica);
            }
        }
        return result;
    }

    public ContentReplica getContent(UUID contentId) {
        if (contentId == null) {
            return null;
        }
        return contentReplicaRepository.findById(contentId)
                .orElseGet(() -> fetchAndSaveContent(contentId));
    }

    private List<ContentReplica> fetchAndSaveContents(Collection<UUID> contentIds) {
        try {
            List<ContentDto> contentDtos = contentGrpcClient.getContentsByIds(contentIds);
            if (!contentDtos.isEmpty()) {
                return contentReplicaWriter.saveAllFromDtos(contentDtos);
            }
        } catch (Exception e) {
            log.error("Failed to batch fetch and save contents via gRPC for {} contentIds", contentIds.size(), e);
        }
        return Collections.emptyList();
    }

    private ContentReplica fetchAndSaveContent(UUID contentId) {
        try {
            ContentDto contentDto = contentGrpcClient.getContentById(contentId);
            if (contentDto != null) {
                return contentReplicaWriter.saveFromDto(contentDto);
            }
        } catch (Exception e) {
            log.error("Failed to fetch and save content via gRPC for contentId: {}", contentId, e);
        }
        return null;
    }
}
