package org.codeit.sb06.team03.mopl.controller;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.dto.request.FollowRequest;
import org.codeit.sb06.team03.mopl.dto.response.FollowDto;
import org.codeit.sb06.team03.mopl.service.FollowService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/follows")
public class FollowController implements FollowApi {

    private final FollowService followService;

    @Override
    @PostMapping
    public ResponseEntity<FollowDto> postFollows(@RequestBody FollowRequest request,
            @AuthenticationPrincipal UUID userId) {
        UUID followeeId = request.followeeId();
        FollowDto response = followService.follow(followeeId, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Override
    @GetMapping("/followed-by-me")
    public ResponseEntity<Boolean> getFollowsFollowedByMe(@RequestParam String followeeId,
            @AuthenticationPrincipal UUID userId) {
        UUID followeeUUID = UUID.fromString(followeeId);
        boolean response = followService.followedByMe(followeeUUID, userId);
        return ResponseEntity.ok(response);
    }

    @Override
    @GetMapping("/count")
    public ResponseEntity<Long> getFollowersCount(@RequestParam UUID followeeId) {
        long response = followService.count(followeeId);
        return ResponseEntity.ok(response);
    }

    @Override
    @DeleteMapping("/{followId}")
    public ResponseEntity<Void> deleteFollows(@PathVariable UUID followId,
            @AuthenticationPrincipal UUID userId) {
        UUID followeeId = followId;
        followService.unfollow(userId, followeeId);
        return ResponseEntity.noContent().build();
    }
}
