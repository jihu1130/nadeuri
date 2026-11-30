package com.example.nadeuri.dm.domain;

import com.example.nadeuri.global.util.Times;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 개인 채팅 메시지 (V19) */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "dm_message", indexes = @Index(name = "idx_dm_message_room", columnList = "room_id, id"))
public class DmMessage {

    public static final int MAX_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Column(name = "sender_id", nullable = false)
    private Long senderId;

    @Column(nullable = false, length = MAX_LENGTH)
    private String content;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public DmMessage(Long roomId, Long senderId, String content) {
        this.roomId = roomId;
        this.senderId = senderId;
        this.content = content;
        this.createdAt = Times.now();
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** 지우면 내용을 남기지 않는다 */
    public void delete() {
        if (isDeleted()) return;
        this.content = "";
        this.deletedAt = Times.now();
    }
}
