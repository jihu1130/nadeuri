package com.example.nadeuri.dm.domain;

import com.example.nadeuri.global.util.Times;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/** 두 사람의 개인 채팅방 (한 쌍에 하나, V19). 값은 DmRoomRepository의 UPDATE로만 바꾼다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "dm_room", uniqueConstraints = {
        @UniqueConstraint(name = "uk_dm_room_public", columnNames = "public_id"),
        @UniqueConstraint(name = "uk_dm_room_pair", columnNames = {"user_low", "user_high"})},
        indexes = @Index(name = "idx_dm_room_high", columnList = "user_high"))
public class DmRoom {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 36, updatable = false)
    private String publicId = UUID.randomUUID().toString();

    @Column(name = "user_low", nullable = false)
    private Long userLow;

    @Column(name = "user_high", nullable = false)
    private Long userHigh;

    /** 친구가 아니어도 이 방에서는 메시지를 받겠다 (먼저 보냈거나, 내 거래 글 문의) */
    @Column(name = "low_open", nullable = false)
    private boolean lowOpen;

    @Column(name = "high_open", nullable = false)
    private boolean highOpen;

    @Column(name = "low_read_id", nullable = false)
    private long lowReadId;

    @Column(name = "high_read_id", nullable = false)
    private long highReadId;

    /** 0이면 아직 메시지 없음 */
    @Column(name = "last_message_id", nullable = false)
    private long lastMessageId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public DmRoom(Long a, Long b) {
        this.userLow = Math.min(a, b);
        this.userHigh = Math.max(a, b);
        this.createdAt = Times.now();
    }

    public boolean has(Long userId) {
        return userLow.equals(userId) || userHigh.equals(userId);
    }

    public Long other(Long userId) {
        return userLow.equals(userId) ? userHigh : userLow;
    }

    public boolean isOpenFor(Long userId) {
        return userLow.equals(userId) ? lowOpen : highOpen;
    }

    public long readIdOf(Long userId) {
        return userLow.equals(userId) ? lowReadId : highReadId;
    }
}
