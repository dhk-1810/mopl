package org.codeit.sb06.team03.mopl.repository;

import com.querydsl.core.types.Order;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.Predicate;
import com.querydsl.core.types.dsl.BooleanExpression;
import io.github.openfeign.querydsl.jpa.spring.repository.QuerydslJpaRepository;
import org.codeit.sb06.team03.mopl.dto.request.CursorRequestUserDto;
import org.codeit.sb06.team03.mopl.entity.User;
import org.codeit.sb06.team03.mopl.enums.Role;
import org.springframework.lang.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.codeit.sb06.team03.mopl.entity.QUser.user;

public interface UserRepository extends QuerydslJpaRepository<User, UUID> {

    boolean existsByEmail(String email);

    Optional<User> findByEmail(String email);

    default List<User> findAllUsers(CursorRequestUserDto query) {
        final boolean isAscending = query.sortDirection() != null &&
                (query.sortDirection().equalsIgnoreCase("ASCENDING") || query.sortDirection().equalsIgnoreCase("ASC"));
        final Order order = isAscending ? Order.ASC : Order.DESC;

        Predicate[] predicates = {
                emailLikePredicate(query.emailLike()),
                roleEqualPredicate(query.roleEqual()),
                isLockedPredicate(query.isLocked()),
                cursorExpressionPredicate(query.cursor(), query.idAfter(), isAscending, query.sortBy())
        };

        return select(user)
                .from(user)
                .where(predicates)
                .orderBy(orderByCursor(order, query.sortBy()), new OrderSpecifier<>(order, user.id))
                .limit(1L + query.limit())
                .fetch();
    }

    default Long count(CursorRequestUserDto query) {
        Long count = select(user.count())
                .from(user)
                .where(
                        emailLikePredicate(query.emailLike()),
                        roleEqualPredicate(query.roleEqual()),
                        isLockedPredicate(query.isLocked())
                )
                .fetchOne();

        return count == null ? 0L : count;
    }

    @Nullable
    private static BooleanExpression emailLikePredicate(@Nullable String emailLike) {
        if (emailLike == null || emailLike.isBlank()) {
            return null;
        }
        return user.email.containsIgnoreCase(emailLike);
    }

    @Nullable
    private static BooleanExpression roleEqualPredicate(@Nullable String roleEqual) {
        return roleEqual == null ? null : user.role.eq(Role.parse(roleEqual));
    }

    @Nullable
    private static BooleanExpression isLockedPredicate(@Nullable Boolean isLocked) {
        return isLocked == null ? null : user.locked.eq(isLocked);
    }

    @Nullable
    private static BooleanExpression cursorExpressionPredicate(
            @Nullable String cursor,
            @Nullable String idAfter,
            boolean isAscending,
            String sortBy
    ) {
        if (cursor == null || idAfter == null) {
            return null;
        }

        final UUID idAfterUuid = UUID.fromString(idAfter);
        return switch (sortBy) {
            case "name" -> isAscending
                    ? user.name.gt(cursor).or(user.name.eq(cursor).and(user.id.gt(idAfterUuid)))
                    : user.name.lt(cursor).or(user.name.eq(cursor).and(user.id.lt(idAfterUuid)));
            case "email" -> isAscending
                    ? user.email.gt(cursor).or(user.email.eq(cursor).and(user.id.gt(idAfterUuid)))
                    : user.email.lt(cursor).or(user.email.eq(cursor).and(user.id.lt(idAfterUuid)));
            case "createdAt" -> {
                final Instant createdAtCursor = Instant.parse(cursor);
                yield isAscending
                        ? user.createdAt.gt(createdAtCursor).or(user.createdAt.eq(createdAtCursor).and(user.id.gt(idAfterUuid)))
                        : user.createdAt.lt(createdAtCursor).or(user.createdAt.eq(createdAtCursor).and(user.id.lt(idAfterUuid)));
            }
            case "isLocked" -> {
                final boolean isLockedCursor = Boolean.parseBoolean(cursor);
                yield isAscending
                        ? user.locked.gt(isLockedCursor).or(user.locked.eq(isLockedCursor).and(user.id.gt(idAfterUuid)))
                        : user.locked.lt(isLockedCursor).or(user.locked.eq(isLockedCursor).and(user.id.lt(idAfterUuid)));
            }
            default -> {
                final Role roleCursor = Role.parse(cursor);
                yield isAscending
                        ? user.role.gt(roleCursor).or(user.role.eq(roleCursor).and(user.id.gt(idAfterUuid)))
                        : user.role.lt(roleCursor).or(user.role.eq(roleCursor).and(user.id.lt(idAfterUuid)));
            }
        };
    }

    private static OrderSpecifier<?> orderByCursor(Order order, String sortBy) {
        return switch (sortBy) {
            case "name" -> new OrderSpecifier<>(order, user.name);
            case "email" -> new OrderSpecifier<>(order, user.email);
            case "createdAt" -> new OrderSpecifier<>(order, user.createdAt);
            case "isLocked" -> new OrderSpecifier<>(order, user.locked);
            default -> new OrderSpecifier<>(order, user.role);
        };
    }
}
