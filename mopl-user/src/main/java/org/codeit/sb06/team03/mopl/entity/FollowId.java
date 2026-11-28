package org.codeit.sb06.team03.mopl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

@NoArgsConstructor
@AllArgsConstructor
@Getter
@EqualsAndHashCode
@Embeddable
public class FollowId implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull
    @Column(name = "followee_id", nullable = false)
    private UUID followeeId;

    @NotNull
    @Column(name = "follower_id", nullable = false)
    private UUID followerId;
}
