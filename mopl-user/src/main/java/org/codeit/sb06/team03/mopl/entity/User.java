package org.codeit.sb06.team03.mopl.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.codeit.sb06.team03.mopl.enums.Role;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import org.springframework.lang.Nullable;

import java.time.Instant;
import java.util.UUID;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(name = "users")
@SQLDelete(sql = "UPDATE users SET deleted_at = NOW() WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class User {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @NotNull
    @CreatedDate
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private short version;

    @NotNull
    @Column(name = "email", nullable = false, unique = true)
    private String email;

    @NotNull
    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "image_key")
    private String imageKey;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private Role role;

    @Column(name = "locked", nullable = false)
    private boolean locked;

    @Column(name = "local_linked", nullable = false, columnDefinition = "boolean default false")
    private boolean localLinked;

    @Column(name = "google_linked", nullable = false, columnDefinition = "boolean default false")
    private boolean googleLinked;

    @Column(name = "kakao_linked", nullable = false, columnDefinition = "boolean default false")
    private boolean kakaoLinked;

    public static User create(UUID id, String email, String name) {
        return create(id, email, name, "LOCAL");
    }

    public static User create(UUID id, String email, String name, @Nullable String initialProvider) {
        User user = new User();
        user.id = id != null ? id : UUID.randomUUID();
        user.email = email;
        user.name = (name != null && !name.isBlank()) ? name : email;
        user.role = Role.USER;
        user.locked = false;
        user.linkProvider(initialProvider != null && !initialProvider.isBlank() ? initialProvider : "LOCAL");
        return user;
    }

    public boolean linkProvider(@Nullable String provider) {
        if (provider == null || provider.isBlank()) {
            return false;
        }
        return switch (provider.trim().toUpperCase()) {
            case "LOCAL" -> {
                if (this.localLinked) yield false;
                this.localLinked = true;
                yield true;
            }
            case "GOOGLE" -> {
                if (this.googleLinked) yield false;
                this.googleLinked = true;
                yield true;
            }
            case "KAKAO" -> {
                if (this.kakaoLinked) yield false;
                this.kakaoLinked = true;
                yield true;
            }
            default -> false;
        };
    }

    public boolean updateRole(Role newRole) {
        if (this.role != newRole) {
            this.role = newRole;
            return true;
        }
        return false;
    }

    public boolean updateLocked(boolean newLocked) {
        if (this.locked != newLocked) {
            this.locked = newLocked;
            return true;
        }
        return false;
    }

    public void updateProfile(String name, @Nullable String imageKey) {
        this.name = name;
        if (imageKey != null && !imageKey.isBlank()) {
            this.imageKey = imageKey;
        }
    }

    public boolean isDeleted() {
        return this.deletedAt != null;
    }
}
