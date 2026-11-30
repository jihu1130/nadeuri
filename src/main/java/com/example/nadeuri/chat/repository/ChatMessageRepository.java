package com.example.nadeuri.chat.repository;

import com.example.nadeuri.chat.domain.ChatMessage;
import com.example.nadeuri.chat.dto.ChatMessageView;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /**
     * id가 beforeId보다 작은 메시지를 최신 순으로 (이전 메시지 불러오기).
     * 회원과는 외래키가 없어서 user_id로 직접 잇는다. 회원이 없으면 닉네임은 null.
     * 보는 사람(viewerId)이 차단한 사람의 메시지는 뺀다.
     */
    @Query("""
            SELECT new com.example.nadeuri.chat.dto.ChatMessageView(
                       m.id, u.publicId, u.nickname, u.profileImageUrl, m.content, m.createdAt,
                       CASE WHEN m.deletedAt IS NULL THEN false ELSE true END,
                       CASE WHEN m.editedAt IS NULL THEN false ELSE true END)
            FROM ChatMessage m LEFT JOIN User u ON u.id = m.userId
            WHERE m.gatheringId = :gatheringId AND m.id < :beforeId
              AND NOT EXISTS (SELECT 1 FROM UserBlock b WHERE b.userId = :viewerId AND b.blockedUserId = m.userId)
            ORDER BY m.id DESC
            """)
    List<ChatMessageView> findBefore(@Param("gatheringId") Long gatheringId, @Param("viewerId") Long viewerId, @Param("beforeId") long beforeId,
                                     Pageable limit);

    /** id가 afterId보다 큰 메시지를 오래된 순으로 (연결이 끊겼다 다시 붙었을 때 빠진 것 채우기) */
    @Query("""
            SELECT new com.example.nadeuri.chat.dto.ChatMessageView(
                       m.id, u.publicId, u.nickname, u.profileImageUrl, m.content, m.createdAt,
                       CASE WHEN m.deletedAt IS NULL THEN false ELSE true END,
                       CASE WHEN m.editedAt IS NULL THEN false ELSE true END)
            FROM ChatMessage m LEFT JOIN User u ON u.id = m.userId
            WHERE m.gatheringId = :gatheringId AND m.id > :afterId
              AND NOT EXISTS (SELECT 1 FROM UserBlock b WHERE b.userId = :viewerId AND b.blockedUserId = m.userId)
            ORDER BY m.id ASC
            """)
    List<ChatMessageView> findAfter(@Param("gatheringId") Long gatheringId, @Param("viewerId") Long viewerId, @Param("afterId") long afterId,
                                    Pageable limit);

    /** 이 모임의 마지막 메시지 id. 메시지가 없으면 0 */
    @Query("SELECT COALESCE(MAX(m.id), 0) FROM ChatMessage m WHERE m.gatheringId = :gatheringId")
    long findLastId(@Param("gatheringId") Long gatheringId);

    /**
     * 회원의 안 읽은 메시지를 모임마다 센다 (내 메시지·지운 메시지·차단한 사람의 메시지 제외).
     * 한 줄: [모임 공개 UUID, 모임 이름, 활동 태그, 안 읽은 수, 그중 나를 부른 수, 마지막 안 읽은 메시지 id, 알림 설정]
     */
    @Query("""
            SELECT g.publicId, g.title, g.tag, COUNT(m.id), COUNT(mm.userId), MAX(m.id), p.chatNotify
            FROM Participant p
            JOIN Gathering g ON g.id = p.gatheringId
            JOIN ChatMessage m ON m.gatheringId = p.gatheringId AND m.id > p.chatReadId
                 AND m.userId <> :userId AND m.deletedAt IS NULL
                 AND NOT EXISTS (SELECT 1 FROM UserBlock b WHERE b.userId = :userId AND b.blockedUserId = m.userId)
            LEFT JOIN ChatMessageMention mm ON mm.messageId = m.id AND mm.userId = :userId
            WHERE p.userId = :userId
            GROUP BY g.publicId, g.title, g.tag, p.chatNotify
            """)
    List<Object[]> countUnread(@Param("userId") Long userId);

    /** 모임을 지울 때: 그 모임 메시지들의 수정 기록 (메시지보다 먼저 지운다) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ChatMessageRevision r WHERE r.messageId IN "
            + "(SELECT m.id FROM ChatMessage m WHERE m.gatheringId = :gatheringId)")
    int deleteRevisionsByGatheringId(@Param("gatheringId") Long gatheringId);

    /** 모임을 지울 때: 그 모임 메시지들의 @멘션 기록 (메시지보다 먼저 지운다) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ChatMessageMention mm WHERE mm.messageId IN "
            + "(SELECT m.id FROM ChatMessage m WHERE m.gatheringId = :gatheringId)")
    int deleteMentionsByGatheringId(@Param("gatheringId") Long gatheringId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ChatMessage m WHERE m.gatheringId = :gatheringId")
    int deleteAllByGatheringId(@Param("gatheringId") Long gatheringId);
}
