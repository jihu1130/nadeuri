package com.example.nadeuri.friend.repository;

import com.example.nadeuri.friend.domain.Friendship;
import com.example.nadeuri.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FriendshipRepository extends JpaRepository<Friendship, Long> {

    Optional<Friendship> findByUserLowAndUserHigh(Long userLow, Long userHigh);

    boolean existsByUserLowAndUserHighAndAcceptedTrue(Long userLow, Long userHigh);

    /** 친구들 (닉네임 순) */
    @Query("""
            SELECT u FROM Friendship f JOIN User u ON u.id = CASE WHEN f.userLow = :me THEN f.userHigh ELSE f.userLow END
            WHERE (f.userLow = :me OR f.userHigh = :me) AND f.accepted = true ORDER BY u.nickname, u.id
            """)
    List<User> findFriends(@Param("me") Long me);

    /** 나에게 온 요청 (최근 순) */
    @Query("""
            SELECT u FROM Friendship f JOIN User u ON u.id = f.requesterId
            WHERE (f.userLow = :me OR f.userHigh = :me) AND f.requesterId <> :me AND f.accepted = false ORDER BY f.id DESC
            """)
    List<User> findReceived(@Param("me") Long me);

    /** 내가 보낸 요청 (최근 순) */
    @Query("""
            SELECT u FROM Friendship f JOIN User u ON u.id = CASE WHEN f.userLow = :me THEN f.userHigh ELSE f.userLow END
            WHERE f.requesterId = :me AND f.accepted = false ORDER BY f.id DESC
            """)
    List<User> findSent(@Param("me") Long me);

    @Query("SELECT COUNT(f) FROM Friendship f WHERE f.requesterId = :me AND f.accepted = false")
    long countSent(@Param("me") Long me);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM Friendship f WHERE f.userLow = :low AND f.userHigh = :high")
    int deletePair(@Param("low") Long low, @Param("high") Long high);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM Friendship f WHERE f.userLow = :userId OR f.userHigh = :userId")
    int deleteAllOf(@Param("userId") Long userId);
}
