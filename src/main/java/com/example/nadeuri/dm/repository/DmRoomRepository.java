package com.example.nadeuri.dm.repository;

import com.example.nadeuri.dm.domain.DmRoom;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DmRoomRepository extends JpaRepository<DmRoom, Long> {

    Optional<DmRoom> findByPublicId(String publicId);

    Optional<DmRoom> findByUserLowAndUserHigh(Long userLow, Long userHigh);

    /** 내 방 목록 (메시지가 있는 방, 최근 순). 한 줄: [DmRoom, 상대 User, 마지막 DmMessage] */
    @Query("""
            SELECT r, u, m FROM DmRoom r
            JOIN User u ON u.id = CASE WHEN r.userLow = :me THEN r.userHigh ELSE r.userLow END
            JOIN DmMessage m ON m.id = r.lastMessageId
            WHERE r.userLow = :me OR r.userHigh = :me
            ORDER BY r.lastMessageId DESC
            """)
    List<Object[]> findMine(@Param("me") Long me, Pageable limit);

    /** 안 읽은 개인 채팅. 한 줄: [방 공개 UUID, 상대 닉네임, 안 읽은 수, 마지막 안 읽은 메시지 id] (차단한 사람 제외) */
    @Query("""
            SELECT r.publicId, u.nickname, COUNT(m.id), MAX(m.id) FROM DmRoom r
            JOIN User u ON u.id = CASE WHEN r.userLow = :me THEN r.userHigh ELSE r.userLow END
            JOIN DmMessage m ON m.roomId = r.id AND m.senderId <> :me AND m.deletedAt IS NULL
                 AND m.id > CASE WHEN r.userLow = :me THEN r.lowReadId ELSE r.highReadId END
            WHERE (r.userLow = :me OR r.userHigh = :me)
              AND NOT EXISTS (SELECT 1 FROM UserBlock b WHERE b.userId = :me AND b.blockedUserId = u.id)
            GROUP BY r.publicId, u.nickname
            """)
    List<Object[]> countUnread(@Param("me") Long me);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DmRoom r SET r.lastMessageId = :messageId WHERE r.id = :id AND r.lastMessageId < :messageId")
    int touch(@Param("id") Long id, @Param("messageId") long messageId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DmRoom r SET r.lowOpen = true WHERE r.id = :id")
    int openLow(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DmRoom r SET r.highOpen = true WHERE r.id = :id")
    int openHigh(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DmRoom r SET r.lowOpen = false WHERE r.userLow = :low AND r.userHigh = :high")
    int closeLow(@Param("low") Long low, @Param("high") Long high);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DmRoom r SET r.highOpen = false WHERE r.userLow = :low AND r.userHigh = :high")
    int closeHigh(@Param("low") Long low, @Param("high") Long high);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DmRoom r SET r.lowReadId = :id WHERE r.id = :room AND r.lowReadId < :id")
    int readLow(@Param("room") Long room, @Param("id") long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DmRoom r SET r.highReadId = :id WHERE r.id = :room AND r.highReadId < :id")
    int readHigh(@Param("room") Long room, @Param("id") long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM DmRoom r WHERE r.userLow = :userId OR r.userHigh = :userId")
    int deleteAllOf(@Param("userId") Long userId);
}
