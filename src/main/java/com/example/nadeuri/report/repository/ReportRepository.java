package com.example.nadeuri.report.repository;

import com.example.nadeuri.report.domain.Report;
import com.example.nadeuri.report.domain.ReportStatus;
import com.example.nadeuri.report.domain.ReportTarget;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ReportRepository extends JpaRepository<Report, Long> {

    boolean existsByReporterIdAndTargetTypeAndTargetIdAndStatus(Long reporterId, ReportTarget type, Long targetId, ReportStatus status);

    long countByReporterIdAndCreatedAtAfter(Long reporterId, LocalDateTime after);

    long countByStatus(ReportStatus status);

    List<Report> findByTargetTypeAndTargetIdAndStatus(ReportTarget type, Long targetId, ReportStatus status);

    /** 한 줄: [Report, 신고한 User(없으면 null), 신고된 User(없으면 null), 신고된 회원이 조치받은 횟수] */
    @Query("""
            SELECT r, a, t, (SELECT COUNT(x) FROM Report x WHERE x.targetUserId = r.targetUserId
                             AND x.status = com.example.nadeuri.report.domain.ReportStatus.RESOLVED)
            FROM Report r LEFT JOIN User a ON a.id = r.reporterId LEFT JOIN User t ON t.id = r.targetUserId
            WHERE r.status = :status ORDER BY r.id DESC
            """)
    List<Object[]> findRows(@Param("status") ReportStatus status, Pageable page);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Report r SET r.reporterId = NULL WHERE r.reporterId = :userId")
    int forgetReporter(@Param("userId") Long userId);

    /** 탈퇴한 회원에 대한 끝난 신고는 지운다 (처리 전 신고는 남김) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM Report r WHERE r.targetUserId = :userId AND r.status <> com.example.nadeuri.report.domain.ReportStatus.OPEN")
    int deleteHandledOf(@Param("userId") Long userId);
}
