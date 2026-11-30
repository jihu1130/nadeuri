package com.example.nadeuri.notification.domain;

import com.example.nadeuri.global.util.Times;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/** 알림창 소식 한 건 (V16). 보낸 사람 이름은 저장하지 않고 볼 때 회원에서 읽는다 (탈퇴하면 이름이 남지 않게) */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "notification", indexes = {
        @Index(name = "idx_notification_user", columnList = "user_id, id"),
        @Index(name = "idx_notification_gathering", columnList = "gathering_id")})
public class Notification {

    public static final int DETAIL_MAX = 300;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 받는 사람 users.id */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private NotificationType type;

    /** 없어진 모임이면 null */
    @Column(name = "gathering_id")
    private Long gatheringId;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(length = DETAIL_MAX)
    private String detail;

    /** 모임이 아닌 곳으로 갈 때의 주소 (친구, 이야기 글). 모임 소식이면 null */
    @Column(length = 200)
    private String link;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    public Notification(Long userId, NotificationType type, Long gatheringId, String title, Long actorUserId, String detail) {
        this.userId = userId;
        this.type = type;
        this.gatheringId = gatheringId;
        this.title = title;
        this.actorUserId = actorUserId;
        this.detail = detail == null || detail.length() <= DETAIL_MAX ? detail : detail.substring(0, DETAIL_MAX - 1) + "…";
        this.createdAt = Times.now();
    }

    public Notification(Long userId, NotificationType type, String title, Long actorUserId, String detail, String link) {
        this(userId, type, null, title, actorUserId, detail);
        this.link = link;
    }
}
