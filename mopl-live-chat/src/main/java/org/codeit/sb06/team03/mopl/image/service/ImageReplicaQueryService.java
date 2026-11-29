package org.codeit.sb06.team03.mopl.image.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.ImageGrpcClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
public class ImageReplicaQueryService {

    private final ImageGrpcClient imageGrpcClient;

    public String getPresignedUrl(String imageKey) {
        if (imageKey == null || imageKey.isBlank()) {
            return null;
        }
        if (imageKey.startsWith("http://") || imageKey.startsWith("https://")) {
            return imageKey;
        }

        ImageGrpcClient.ImageDto imageDto = imageGrpcClient.getPresignedUrl(imageKey);
        if (imageDto != null && imageDto.presignedUrl() != null && !imageDto.presignedUrl().isBlank()) {
            return imageDto.presignedUrl();
        }

        return imageKey;
    }

    public Map<String, String> getPresignedUrls(List<String> imageKeys) {
        if (imageKeys == null || imageKeys.isEmpty()) {
            return Map.of();
        }
        Set<String> distinctKeys = imageKeys.stream()
                .filter(key -> key != null && !key.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (distinctKeys.isEmpty()) {
            return Map.of();
        }

        Map<String, String> result = new HashMap<>();
        List<String> s3Keys = new ArrayList<>();
        for (String key : distinctKeys) {
            if (key.startsWith("http://") || key.startsWith("https://")) {
                result.put(key, key);
            } else {
                s3Keys.add(key);
            }
        }

        if (!s3Keys.isEmpty()) {
            for (ImageGrpcClient.ImageDto dto : imageGrpcClient.getPresignedUrls(s3Keys)) {
                if (dto.key() != null && dto.presignedUrl() != null && !dto.presignedUrl().isBlank()) {
                    result.put(dto.key(), dto.presignedUrl());
                }
            }
            for (String key : s3Keys) {
                result.putIfAbsent(key, key);
            }
        }

        return result;
    }
}
