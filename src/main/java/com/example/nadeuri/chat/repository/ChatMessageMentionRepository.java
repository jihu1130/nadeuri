package com.example.nadeuri.chat.repository;

import com.example.nadeuri.chat.domain.ChatMessageMention;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ChatMessageMentionRepository extends JpaRepository<ChatMessageMention, ChatMessageMention.Key> {

    /** 메시지 id → 불린 사람의 공개 UUID (탈퇴한 회원은 빠진다) */
    @Query("""
            SELECT mm.messageId, u.publicId FROM ChatMessageMention mm JOIN User u ON u.id = mm.userId
            WHERE mm.messageId IN :messageIds
            """)
    List<Object[]> findPublicIdsByMessageIds(@Param("messageIds") Collection<Long> messageIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ChatMessageMention mm WHERE mm.messageId = :messageId")
    int deleteAllByMessageId(@Param("messageId") Long messageId);

    /** 탈퇴: 이 회원을 부른 기록 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ChatMessageMention mm WHERE mm.userId = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);
}
