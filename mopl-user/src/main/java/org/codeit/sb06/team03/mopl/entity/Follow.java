package org.codeit.sb06.team03.mopl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(
        name = "follows",
        indexes = @Index(name = "idx_follows_follower_id", columnList = "follower_id")
)
public class Follow implements Persistable<FollowId> {

    @EmbeddedId
    private FollowId id;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static Follow create(UUID followeeId, UUID followerId) {
        Follow follow = new Follow();
        follow.id = new FollowId(followeeId, followerId);
        return follow;
    }

    @Override
    public boolean isNew() {
        return createdAt == null;
    }
}
