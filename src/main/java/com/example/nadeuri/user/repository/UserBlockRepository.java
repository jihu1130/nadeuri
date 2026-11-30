package com.example.nadeuri.user.repository;

import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.domain.UserBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;

public interface UserBlockRepository extends JpaRepository<UserBlock, UserBlock.Key> {

    /** 내가 차단한 회원 id들 */
    @Query("SELECT b.blockedUserId FROM UserBlock b WHERE b.userId = :userId")
    Set<Long> findBlockedIds(@Param("userId") Long userId);

    /** 이 회원을 차단한 사람들 (그 사람들에게는 이 회원의 채팅을 보내지 않는다) */
    @Query("SELECT b.userId FROM UserBlock b WHERE b.blockedUserId = :blockedUserId")
    Set<Long> findBlockerIds(@Param("blockedUserId") Long blockedUserId);

    /** 둘 중 한쪽이라도 차단했는지 */
    @Query("SELECT COUNT(b) > 0 FROM UserBlock b WHERE (b.userId = :a AND b.blockedUserId = :b) OR (b.userId = :b AND b.blockedUserId = :a)")
    boolean existsBetween(@Param("a") Long a, @Param("b") Long b);

    /** 내가 차단한 회원들 (최근에 차단한 사람 먼저) */
    @Query("SELECT u FROM UserBlock b JOIN User u ON u.id = b.blockedUserId WHERE b.userId = :userId ORDER BY b.createdAt DESC, u.id")
    List<User> findBlockedUsers(@Param("userId") Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM UserBlock b WHERE b.userId = :userId AND b.blockedUserId = :blockedUserId")
    int deleteOne(@Param("userId") Long userId, @Param("blockedUserId") Long blockedUserId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM UserBlock b WHERE b.userId = :userId OR b.blockedUserId = :userId")
    int deleteAllOf(@Param("userId") Long userId);
}
