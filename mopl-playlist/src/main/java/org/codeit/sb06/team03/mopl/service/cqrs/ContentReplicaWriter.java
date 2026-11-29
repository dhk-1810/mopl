package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.dto.response.ContentDto;
import org.codeit.sb06.team03.mopl.entity.cqrs.ContentReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.ContentReplicaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * AOP Self-Invocation 방지를 위해 별도 클래스로 분리.
 */
@RequiredArgsConstructor
@Component
public class ContentReplicaWriter {

    private final ContentReplicaRepository contentReplicaRepository;

    @Transactional(value = "playlistTransactionManager", propagation = Propagation.REQUIRES_NEW)
    public ContentReplica saveFromDto(ContentDto contentDto) {
        if (contentDto == null) {
            return null;
        }
        return contentReplicaRepository.save(toContentReplica(contentDto));
    }

    @Transactional(value = "playlistTransactionManager", propagation = Propagation.REQUIRES_NEW)
    public List<ContentReplica> saveAllFromDtos(Collection<ContentDto> contentDtos) {
        if (contentDtos == null || contentDtos.isEmpty()) {
            return Collections.emptyList();
        }
        List<ContentReplica> replicas = contentDtos.stream()
                .filter(Objects::nonNull)
                .map(this::toContentReplica)
                .toList();
        if (replicas.isEmpty()) {
            return Collections.emptyList();
        }
        return contentReplicaRepository.saveAll(replicas);
    }

    private ContentReplica toContentReplica(ContentDto contentDto) {
        String tags = contentDto.tags() != null ? String.join(",", contentDto.tags()) : "";
        return ContentReplica.create(
                contentDto.id(),
                contentDto.type(),
                contentDto.title(),
                contentDto.description(),
                contentDto.thumbnailUrl(),
                tags,
                contentDto.averageRating(),
                contentDto.reviewCount(),
                contentDto.watcherCount()
        );
    }
}
