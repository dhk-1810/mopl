package org.codeit.sb06.team03.mopl.entity.cqrs;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
@Entity
@Table(name = "follow_replicas")
public class FollowReplica {

    @EmbeddedId
    private FollowReplicaId id;

    public FollowReplica(FollowReplicaId id) {
        this.id = id;
    }

    public static FollowReplica create(UUID followeeId, UUID followerId) {
        return new FollowReplica(new FollowReplicaId(followeeId, followerId));
    }

    @NoArgsConstructor
    @Getter
    @Embeddable
    public static class FollowReplicaId implements Serializable {
        private static final long serialVersionUID = 1L;

        @Column(name = "followee_id")
        private UUID followeeId;

        @Column(name = "follower_id")
        private UUID followerId;

        public FollowReplicaId(UUID followeeId, UUID followerId) {
            this.followeeId = followeeId;
            this.followerId = followerId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            FollowReplicaId that = (FollowReplicaId) o;
            return Objects.equals(followeeId, that.followeeId) && Objects.equals(followerId, that.followerId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(followeeId, followerId);
        }
    }
}
