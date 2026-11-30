package com.example.nadeuri.friend.domain;

import com.example.nadeuri.global.util.Times;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 두 사람의 친구 관계 또는 친구 요청 (한 쌍에 한 줄, V19) */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "friendship",
        uniqueConstraints = @UniqueConstraint(name = "uk_friendship_pair", columnNames = {"user_low", "user_high"}),
        indexes = @Index(name = "idx_friendship_high", columnList = "user_high"))
public class Friendship {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_low", nullable = false)
    private Long userLow;

    @Column(name = "user_high", nullable = false)
    private Long userHigh;

    /** 먼저 요청한 사람 */
    @Column(name = "requester_id", nullable = false)
    private Long requesterId;

    @Column(nullable = false)
    private boolean accepted;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public Friendship(Long requesterId, Long otherId) {
        this.userLow = Math.min(requesterId, otherId);
        this.userHigh = Math.max(requesterId, otherId);
        this.requesterId = requesterId;
        this.createdAt = Times.now();
    }

    public void accept() {
        this.accepted = true;
    }
}
