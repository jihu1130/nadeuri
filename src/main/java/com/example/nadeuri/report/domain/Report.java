package com.example.nadeuri.report.domain;

import com.example.nadeuri.global.util.Times;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/** 신고 한 건 (V21) */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "report", indexes = {
        @Index(name = "idx_report_status", columnList = "status, id"),
        @Index(name = "idx_report_target", columnList = "target_type, target_id"),
        @Index(name = "idx_report_reporter", columnList = "reporter_id, id"),
        @Index(name = "idx_report_target_user", columnList = "target_user_id")})
public class Report {

    public static final int DETAIL_MAX = 500;
    public static final int SNAPSHOT_MAX = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 탈퇴하면 null */
    @Column(name = "reporter_id")
    private Long reporterId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "target_type", nullable = false, length = 20)
    private ReportTarget targetType;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(name = "target_user_id")
    private Long targetUserId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ReportReason reason;

    @Column(length = DETAIL_MAX)
    private String detail;

    /** 신고할 때의 내용 */
    @Column(nullable = false, length = SNAPSHOT_MAX)
    private String snapshot;

    @Column(length = 200)
    private String link;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ReportStatus status = ReportStatus.OPEN;

    @Column(name = "handled_by")
    private Long handledBy;

    @Column(name = "handled_at")
    private LocalDateTime handledAt;

    @Column(length = 100)
    private String action;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public Report(Long reporterId, ReportTarget targetType, Long targetId, Long targetUserId,
                  ReportReason reason, String detail, String snapshot, String link) {
        this.reporterId = reporterId;
        this.targetType = targetType;
        this.targetId = targetId;
        this.targetUserId = targetUserId;
        this.reason = reason;
        this.detail = detail;
        this.snapshot = snapshot.length() <= SNAPSHOT_MAX ? snapshot : snapshot.substring(0, SNAPSHOT_MAX - 1) + "…";
        this.link = link;
        this.createdAt = Times.now();
    }

    public void handle(ReportStatus status, Long adminId, String action) {
        this.status = status;
        this.handledBy = adminId;
        this.handledAt = Times.now();
        this.action = action;
    }
}
