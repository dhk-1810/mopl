package org.codeit.sb06.team03.mopl.controller;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.dto.request.FollowRequest;
import org.codeit.sb06.team03.mopl.dto.response.FollowDto;
import org.codeit.sb06.team03.mopl.service.FollowService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/follows")
public class FollowController implements FollowApi {

    private final FollowService followService;

    @Override
    @PostMapping
    public ResponseEntity<FollowDto> postFollows(@RequestBody FollowRequest request, @RequestHeader(value = "X-User-Id") UUID userId) {
        UUID followeeId = UUID.fromString(request.followeeId());
        FollowDto response = followService.follow(followeeId, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Override
    @GetMapping("/followed-by-me")
    public ResponseEntity<Boolean> getFollowsFollowedByMe(@RequestParam String followeeId, @RequestHeader(value = "X-User-Id") UUID userId) {
        UUID followeeUUID = UUID.fromString(followeeId);
        boolean response = followService.followedByMe(followeeUUID, userId);
        return ResponseEntity.ok(response);
    }

    @Override
    @GetMapping("/count")
    public ResponseEntity<Long> getFollowersCount(@RequestParam String followeeId) {
        long response = followService.count(UUID.fromString(followeeId));
        return ResponseEntity.ok(response);
    }

    @Override
    @DeleteMapping("/{followId}")
    public ResponseEntity<Void> deleteFollows(@PathVariable String followId, @RequestHeader(value = "X-User-Id") UUID userId) {
        UUID followeeId = UUID.fromString(followId);
        followService.unfollow(userId, followeeId);
        return ResponseEntity.noContent().build();
    }
}
