package org.codeit.sb06.team03.mopl.service;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.dto.response.FollowDto;
import org.codeit.sb06.team03.mopl.entity.Follow;
import org.codeit.sb06.team03.mopl.entity.FollowId;
import org.codeit.sb06.team03.mopl.event.FollowedEvent;
import org.codeit.sb06.team03.mopl.event.UnfollowedEvent;
import org.codeit.sb06.team03.mopl.exception.follow.FolloweeNotFoundException;
import org.codeit.sb06.team03.mopl.exception.user.UserNotFoundException;
import org.codeit.sb06.team03.mopl.repository.FollowRepository;
import org.codeit.sb06.team03.mopl.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@RequiredArgsConstructor
@Service
@Transactional
public class FollowService {

    private final FollowRepository followRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public long count(UUID followeeId) {
        return followRepository.countByIdFolloweeId(followeeId);
    }

    @Transactional(readOnly = true)
    public boolean followedByMe(UUID followeeId, UUID followerId) {
        return followRepository.existsById(new FollowId(followeeId, followerId));
    }

    public FollowDto follow(UUID followeeId, UUID followerId) {
        if (!userRepository.existsById(followeeId)) {
            throw new FolloweeNotFoundException(followeeId);
        }

        if (!followeeId.equals(followerId) && !followRepository.existsById(new FollowId(followeeId, followerId))) {
            String followerName = userRepository.findById(followerId)
                    .orElseThrow(() -> new UserNotFoundException(followerId))
                    .getName();
            followRepository.save(Follow.create(followeeId, followerId));
            eventPublisher.publishEvent(new FollowedEvent(followeeId, followerId, followerName));
        }

        return new FollowDto(followeeId, followeeId, followerId);
    }

    public void unfollow(UUID followerId, UUID followeeId) {
        long deleted = followRepository.deleteByIdFolloweeIdAndIdFollowerId(followeeId, followerId);
        if (deleted > 0) {
            eventPublisher.publishEvent(new UnfollowedEvent(followeeId, followerId));
        }
    }
}
