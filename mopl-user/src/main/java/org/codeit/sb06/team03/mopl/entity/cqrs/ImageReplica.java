package org.codeit.sb06.team03.mopl.entity.cqrs;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

import java.time.Instant;
import java.util.UUID;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
@Entity
@Table(name = "image_replicas")
@SQLRestriction("deleted_at IS NULL")
public class ImageReplica {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "image_key", unique = true)
    private String imageKey;

    @Column(name = "presigned_url", length = 1024)
    private String presignedUrl;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "exp")
    private Instant exp;

    public static ImageReplica create(String imageKey, String presignedUrl, Instant exp) {
        ImageReplica replica = new ImageReplica();
        replica.id = UUID.randomUUID();
        replica.imageKey = imageKey;
        replica.presignedUrl = presignedUrl;
        replica.exp = exp;
        replica.deletedAt = null;
        return replica;
    }

    public void update(String presignedUrl, Instant exp) {
        this.presignedUrl = presignedUrl;
        this.exp = exp;
    }

    public boolean isExpired() {
        return exp != null && Instant.now().isAfter(exp);
    }

    public boolean isDeleted() {
        return this.deletedAt != null;
    }
}
