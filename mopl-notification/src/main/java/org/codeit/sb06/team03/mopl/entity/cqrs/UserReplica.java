package org.codeit.sb06.team03.mopl.entity.cqrs;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.util.UUID;

@Entity
@Table(name = "user_replicas")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserReplica {

    @Id
    @Column(name = "user_id")
    private UUID id;

    @Column(nullable = false)
    private String name;

    private String profileImageKey;

    public static UserReplica create(UUID id, String name, String profileImageKey) {
        UserReplica replica = new UserReplica();
        replica.id = id;
        replica.name = name;
        replica.profileImageKey = profileImageKey;
        return replica;
    }

    public void update(String name, String profileImageKey) {
        this.name = name;
        this.profileImageKey = profileImageKey;
    }
}
