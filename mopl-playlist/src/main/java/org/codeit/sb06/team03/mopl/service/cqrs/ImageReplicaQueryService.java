package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.ImageGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.ImageReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.ImageReplicaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
public class ImageReplicaQueryService {

    private final ImageReplicaRepository imageReplicaRepository;
    private final ImageGrpcClient imageGrpcClient;

    @Transactional(value = "playlistTransactionManager")
    public String getPresignedUrl(String imageKey) {
        if (imageKey == null || imageKey.isBlank()) {
            return null;
        }
        if (imageKey.startsWith("http://") || imageKey.startsWith("https://")) {
            return imageKey;
        }

        Optional<ImageReplica> optionalView = imageReplicaRepository.findByImageKey(imageKey);
        if (optionalView.isPresent()) {
            ImageReplica view = optionalView.get();
            if (!view.isExpired() && view.getPresignedUrl() != null && !view.getPresignedUrl().isBlank()) {
                return view.getPresignedUrl();
            }
        }

        return fetchAndSavePresignedUrl(imageKey, optionalView.orElse(null));
    }

    private String fetchAndSavePresignedUrl(String imageKey, ImageReplica existing) {
        ImageGrpcClient.ImageDto imageDto = imageGrpcClient.getPresignedUrl(imageKey);
        if (imageDto == null || imageDto.presignedUrl() == null || imageDto.presignedUrl().isBlank()) {
            return existing != null ? existing.getPresignedUrl() : imageKey;
        }

        try {
            if (existing != null) {
                existing.update(imageDto.presignedUrl(), imageDto.exp());
                imageReplicaRepository.save(existing);
            } else {
                ImageReplica newView = ImageReplica.create(imageKey, imageDto.presignedUrl(), imageDto.exp());
                imageReplicaRepository.save(newView);
            }
        } catch (Exception e) {
            log.warn("Failed to cache replicated ImageReplica for key: {}, error: {}", imageKey, e.getMessage());
        }

        return imageDto.presignedUrl();
    }

    @Transactional(value = "playlistTransactionManager")
    public Map<String, String> getPresignedUrls(List<String> imageKeys) {
        if (imageKeys == null || imageKeys.isEmpty()) {
            return Map.of();
        }
        List<ImageReplica> images = imageReplicaRepository.findByImageKeyIn(imageKeys);
        Map<String, ImageReplica> viewMap = images.stream()
                .collect(Collectors.toMap(
                        ImageReplica::getImageKey,
                        v -> v,
                        (existing, replacement) -> existing
                ));

        return imageKeys.stream()
                .filter(key -> key != null && !key.isBlank())
                .distinct()
                .collect(Collectors.toMap(
                        key -> key,
                        key -> {
                            if (key.startsWith("http://") || key.startsWith("https://")) {
                                return key;
                            }
                            ImageReplica view = viewMap.get(key);
                            if (view != null && !view.isExpired() && view.getPresignedUrl() != null && !view.getPresignedUrl().isBlank()) {
                                return view.getPresignedUrl();
                            }
                            return fetchAndSavePresignedUrl(key, view);
                        },
                        (existing, replacement) -> existing
                ));
    }
}
