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

    public static User create(UUID id, String email, String name) {
        User user = new User();
        user.id = id != null ? id : UUID.randomUUID();
        user.email = email;
        user.name = (name != null && !name.isBlank()) ? name : email;
        user.role = Role.USER;
        user.locked = false;
        return user;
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
