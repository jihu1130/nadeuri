package com.example.nadeuri.report.service;

import com.example.nadeuri.chat.domain.ChatMessage;
import com.example.nadeuri.chat.exception.NotParticipantException;
import com.example.nadeuri.chat.service.ChatService;
import com.example.nadeuri.dm.domain.DmMessage;
import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.gathering.repository.GatheringRepository;
import com.example.nadeuri.gathering.repository.ParticipantRepository;
import com.example.nadeuri.gathering.service.GatheringService;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.notification.domain.NotificationType;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.post.domain.Post;
import com.example.nadeuri.post.domain.PostComment;
import com.example.nadeuri.post.exception.PostNotFoundException;
import com.example.nadeuri.post.service.PostService;
import com.example.nadeuri.report.domain.*;
import com.example.nadeuri.report.dto.ReportRow;
import com.example.nadeuri.report.dto.ReportSubject;
import com.example.nadeuri.report.exception.ReportNotFoundException;
import com.example.nadeuri.report.repository.ReportRepository;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 신고하기와 관리자의 처리.
 * - 내가 볼 수 있는 것만, 내 것이 아닌 것만 신고할 수 있다. 볼 수 없으면 404
 * - 신고할 때의 내용을 함께 저장한다. 개인 채팅은 신고된 그 메시지만 관리자에게 보인다
 * - 신고 수로 자동으로 숨기지 않는다 (여럿이 짜고 악용할 수 있어서). 신고한 사람은 상대에게 알리지 않는다
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportService {

    /** 하루에 할 수 있는 신고 수 */
    public static final int MAX_PER_DAY = 20;
    public static final int PAGE_SIZE = 30;
    /** 정지 일수. 0이면 풀 때까지 */
    public static final List<Integer> SUSPEND_DAYS = List.of(1, 7, 30, 0);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy년 M월 d일 HH:mm");

    private final ReportRepository reports;
    private final UserRepository users;
    private final GatheringRepository gatherings;
    private final ParticipantRepository participants;
    private final GatheringService gatheringService;
    private final PostService posts;
    private final ChatService chat;
    private final DmService dm;
    private final AdminService admins;
    private final NotificationService notifications;

    /**
     * 신고하려는 것을 찾는다.
     * @throws ReportNotFoundException  없거나 볼 수 없음
     * @throws IllegalArgumentException 내 것
     */
    public ReportSubject subject(Long me, ReportTarget type, String id) {
        ReportSubject s;
        try {
            s = switch (type) {
                case POST -> {
                    Post p = posts.visible(me, UUID.fromString(id));
                    yield new ReportSubject(type, p.getId(), p.getAuthorId(), p.getTitle() + "\n" + p.getContent(), p.link());
                }
                case COMMENT -> {
                    PostComment c = posts.visibleComment(me, Long.parseLong(id));
                    yield new ReportSubject(type, c.getId(), c.getUserId(), c.getContent(), posts.linkOf(c));
                }
                case USER -> {
                    User u = users.findByPublicId(id).orElseThrow(ReportNotFoundException::new);
                    yield new ReportSubject(type, u.getId(), u.getId(),
                            u.getNickname() + "#" + u.getTag() + (u.getBio() == null ? "" : "\n" + u.getBio()), "/users/" + u.getPublicId());
                }
                case GATHERING -> {
                    Gathering g = gatherings.findByPublicId(id).orElseThrow(ReportNotFoundException::new);
                    yield new ReportSubject(type, g.getId(), participants.findHostId(g.getId()).orElse(null),
                            g.getTitle() + (g.getDescription() == null ? "" : "\n" + g.getDescription()), "/gatherings/" + g.getPublicId());
                }
                case CHAT -> {
                    ChatMessage m = chat.readable(me, Long.parseLong(id));
                    yield new ReportSubject(type, m.getId(), m.getUserId(), m.getContent(), null);
                }
                case DM -> {
                    DmMessage m = dm.readable(me, Long.parseLong(id));
                    yield new ReportSubject(type, m.getId(), m.getSenderId(), m.getContent(), null);
                }
            };
        } catch (PostNotFoundException | NotParticipantException e) {
            throw new ReportNotFoundException();
        } catch (IllegalArgumentException e) {   // UUID·숫자가 아님, 없는 메시지
            throw new ReportNotFoundException();
        }
        if (me.equals(s.userId())) throw new IllegalArgumentException("내가 쓴 것은 신고할 수 없어요.");
        return s;
    }

    /** @throws IllegalArgumentException 이미 신고했거나 하루 한도를 넘음, 설명이 너무 김 */
    @Transactional
    public void report(Long me, ReportTarget type, String id, ReportReason reason, String detail) {
        ReportSubject s = subject(me, type, id);
        String text = detail == null || detail.isBlank() ? null : detail.replace("\r\n", "\n").strip();
        if (text != null && text.length() > Report.DETAIL_MAX) throw new IllegalArgumentException("설명은 500자까지 쓸 수 있어요.");
        users.lockById(me);   // 빨리 두 번 눌러도 한 건만
        if (reports.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(me, type, s.targetId(), ReportStatus.OPEN)) {
            throw new IllegalArgumentException("이미 신고했어요. 확인하고 있으니 조금만 기다려 주세요.");
        }
        if (reports.countByReporterIdAndCreatedAtAfter(me, Times.now().minusDays(1)) >= MAX_PER_DAY) {
            throw new IllegalArgumentException("신고는 하루에 " + MAX_PER_DAY + "번까지 할 수 있어요.");
        }
        reports.save(new Report(me, type, s.targetId(), s.userId(), reason, text, s.content(), s.link()));
    }

    // ----- 관리자 (부르는 쪽과 여기서 모두 AdminService로 확인) -----

    public List<ReportRow> rows(Long admin, ReportStatus status, int page) {
        admins.require(admin);
        return reports.findRows(status, PageRequest.of(Math.max(0, Math.min(page, 1000)), PAGE_SIZE)).stream()
                .map(r -> new ReportRow((Report) r[0], (User) r[1], (User) r[2], (Long) r[3])).toList();
    }

    public long openCount(Long admin) {
        admins.require(admin);
        return reports.countByStatus(ReportStatus.OPEN);
    }

    /** 문제없음: 이 신고만 닫는다 */
    @Transactional
    public void dismiss(Long admin, Long reportId) {
        Report r = open(admin, reportId);
        r.handle(ReportStatus.DISMISSED, admin, "문제없음");
        tellReporter(r);
    }

    /** 내용 지우기 (회원 신고는 지울 내용이 없다). 같은 것을 신고한 다른 신고도 함께 닫는다 */
    @Transactional
    public void remove(Long admin, Long reportId) {
        Report r = open(admin, reportId);
        if (r.getTargetType() == ReportTarget.USER) throw new IllegalArgumentException("회원 신고는 지울 내용이 없어요.");
        // 먼저 닫는다: 지우면서 영속성 컨텍스트가 비워져도 처리 결과가 남게
        closeAll(r, admin, "내용 지움");
        removeTarget(r);
    }

    private void removeTarget(Report r) {
        Long id = r.getTargetId();
        boolean removed = switch (r.getTargetType()) {
            case POST -> posts.removeByAdmin(id);
            case COMMENT -> posts.removeCommentByAdmin(id);
            case GATHERING -> gatheringService.removeByAdmin(id);
            case CHAT -> chat.removeByAdmin(id);
            case DM -> dm.removeByAdmin(id);
            case USER -> false;
        };
        if (removed) {
            notifications.personal(r.getTargetUserId(), NotificationType.CONTENT_REMOVED, r.getTargetType().getLabel(), null,
                    "이유: " + r.getReason().getLabel(), null);
        }
    }

    /** 이용 정지. removeToo면 내용도 지운다 (회원 신고는 지울 내용이 없어 무시). 같은 것을 신고한 다른 신고도 함께 닫는다 */
    @Transactional
    public void suspend(Long admin, Long reportId, int days, boolean removeToo) {
        Report r = open(admin, reportId);
        if (!SUSPEND_DAYS.contains(days)) throw new IllegalArgumentException("정지 기간을 골라 주세요.");
        User u = r.getTargetUserId() == null ? null : users.lockById(r.getTargetUserId()).orElse(null);
        if (u == null) throw new IllegalArgumentException("이미 탈퇴한 회원이에요.");
        if (admins.isAdmin(u.getId())) throw new IllegalArgumentException("관리자는 정지할 수 없어요.");
        LocalDateTime until = days == 0 ? Times.now().plusYears(100) : Times.now().plusDays(days);
        // 이미 더 긴 정지가 있으면 줄이지 않는다
        if (u.getSuspendedUntil() == null || u.getSuspendedUntil().isBefore(until)) u.suspendUntil(until);
        boolean remove = removeToo && r.getTargetType() != ReportTarget.USER;
        closeAll(r, admin, (days == 0 ? "이용 정지 (풀 때까지)" : "이용 정지 " + days + "일") + (remove ? ", 내용 지움" : ""));
        if (remove) removeTarget(r);
        notifications.personal(u.getId(), NotificationType.SUSPENDED, "이용 정지", null,
                (days == 0 ? "관리자가 풀 때까지" : u.getSuspendedUntil().format(DAY) + "까지") + " 읽기만 할 수 있어요. 이유: "
                        + r.getReason().getLabel(), null);
    }

    /** 정지 풀기 */
    @Transactional
    public void lift(Long admin, UUID userPublicId) {
        admins.require(admin);
        users.findByPublicId(userPublicId.toString()).orElseThrow(ReportNotFoundException::new).suspendUntil(null);
    }

    /** 회원 탈퇴 */
    @Transactional
    public void forget(Long userId) {
        reports.forgetReporter(userId);
        reports.deleteHandledOf(userId);
    }

    private Report open(Long admin, Long reportId) {
        admins.require(admin);
        Report r = reports.findById(reportId).orElseThrow(ReportNotFoundException::new);
        if (r.getStatus() != ReportStatus.OPEN) throw new IllegalArgumentException("이미 처리한 신고예요.");
        return r;
    }

    private void closeAll(Report r, Long admin, String action) {
        Set<Long> told = new HashSet<>();
        for (Report x : reports.findByTargetTypeAndTargetIdAndStatus(r.getTargetType(), r.getTargetId(), ReportStatus.OPEN)) {
            x.handle(ReportStatus.RESOLVED, admin, action);
            if (x.getReporterId() != null && told.add(x.getReporterId())) tellReporter(x);
        }
        reports.flush();
    }

    private void tellReporter(Report r) {
        notifications.personal(r.getReporterId(), NotificationType.REPORT_DONE, r.getTargetType().getLabel() + " 신고", null,
                r.getStatus() == ReportStatus.RESOLVED ? "필요한 조치를 했어요." : "확인했지만 규칙 위반은 아니었어요.", null);
    }
}
