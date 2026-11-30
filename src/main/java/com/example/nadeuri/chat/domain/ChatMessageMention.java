package com.example.nadeuri.chat.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 채팅 메시지에서 @멘션으로 실제로 부른 사람 한 명 (닉네임이 같은 다른 사람과 구분하려고 회원 id로 적는다) */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@IdClass(ChatMessageMention.Key.class)
@Table(name = "chat_message_mention",
        indexes = @Index(name = "idx_chat_message_mention_user", columnList = "user_id"))
public class ChatMessageMention {

    @Id
    @Column(name = "message_id")
    private Long messageId;

    /** 불린 사람 users.id */
    @Id
    @Column(name = "user_id")
    private Long userId;

    public ChatMessageMention(Long messageId, Long userId) {
        this.messageId = messageId;
        this.userId = userId;
    }

    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long messageId;
        private Long userId;
    }
}
