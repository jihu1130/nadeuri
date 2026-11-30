package com.example.nadeuri.user.domain;

import com.example.nadeuri.global.util.Times;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 사용자 차단 한 건: userId가 blockedUserId의 채팅을 보지 않는다 (한쪽 방향, V17) */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@IdClass(UserBlock.Key.class)
@Table(name = "user_block", indexes = @Index(name = "idx_user_block_blocked", columnList = "blocked_user_id"))
public class UserBlock {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "blocked_user_id")
    private Long blockedUserId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public UserBlock(Long userId, Long blockedUserId) {
        this.userId = userId;
        this.blockedUserId = blockedUserId;
        this.createdAt = Times.now();
    }

    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long userId;
        private Long blockedUserId;

        public Key(Long userId, Long blockedUserId) {
            this.userId = userId;
            this.blockedUserId = blockedUserId;
        }
    }
}
