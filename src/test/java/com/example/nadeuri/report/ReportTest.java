package com.example.nadeuri.report;

import com.example.nadeuri.chat.service.ChatService;
import com.example.nadeuri.dm.domain.DmRoom;
import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.friend.service.FriendService;
import com.example.nadeuri.gathering.domain.ActivityTag;
import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.gathering.dto.GatheringCreateRequest;
import com.example.nadeuri.gathering.repository.GatheringRepository;
import com.example.nadeuri.gathering.service.GatheringService;
import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.post.domain.Post;
import com.example.nadeuri.post.domain.PostCategory;
import com.example.nadeuri.post.domain.PostVisibility;
import com.example.nadeuri.post.dto.PostForm;
import com.example.nadeuri.post.exception.PostNotFoundException;
import com.example.nadeuri.post.service.PostService;
import com.example.nadeuri.report.domain.*;
import com.example.nadeuri.report.exception.ReportNotFoundException;
import com.example.nadeuri.report.repository.ReportRepository;
import com.example.nadeuri.report.service.AdminService;
import com.example.nadeuri.report.service.ReportService;
import com.example.nadeuri.report.service.SuspensionService;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.dto.SignUpRequest;
import com.example.nadeuri.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 신고, 관리자 처리, 이용 정지 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class ReportTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ReportService reports;
    @Autowired ReportRepository repository;
    @Autowired AdminService adminService;
    @Autowired SuspensionService suspension;
    @Autowired PostService posts;
    @Autowired ChatService chat;
    @Autowired DmService dm;
    @Autowired FriendService friends;
    @Autowired GatheringService gatherings;
    @Autowired GatheringRepository gatheringRepository;
    @Autowired UserService users;
    @Autowired NotificationService notifications;

    private User admin;

    @BeforeEach
    void admin() {
        admin = user("관리자");
        ReflectionTestUtils.setField(adminService, "admins", Set.of(admin.getPublicId()));
    }

    private User user(String nickname) {
        String username = "r" + (System.nanoTime() % 1_000_000_000L) + SEQ.incrementAndGet();
        return users.signUp(new SignUpRequest(username, "abcd1234", "abcd1234", nickname));
    }

    private static UUID id(User u) {
        return UUID.fromString(u.getPublicId());
    }

    private static RequestPostProcessor as(User u) {
        return oauth2Login().oauth2User(new LoginUser(u.getId(), u.getNickname(), null));
    }

    private Post write(User author, PostVisibility v) {
        return posts.create(author.getId(), new PostForm(PostCategory.PLACE, v, "제목", "나쁜 내용", null, "서울숲", null, null, null,
                List.of(), List.of()), null);
    }

    private Gathering gathering(User host, User... members) {
        Gathering g = gatherings.create(GatheringCreateRequest.of("신고 모임", null, ActivityTag.WALK, "장소", 37.5, 127.0,
                Times.now().plusDays(2), 120, 10), host.getId());
        for (User m : members) gatherings.join(g.getId(), m.getId());
        return g;
    }

    private Report last(User reporter) {
        return repository.findAll().stream().filter(r -> reporter.getId().equals(r.getReporterId()))
                .reduce((a, b) -> b).orElseThrow();
    }

    private Report reportPost(User reporter, Post p) {
        reports.report(reporter.getId(), ReportTarget.POST, p.getPublicId(), ReportReason.ABUSE, "설명");
        return last(reporter);
    }

    @Test
    void 볼_수_있는_남의_것만_한_번씩_신고한다() {
        User a = user("글쓴이"), b = user("신고자");
        Post p = write(a, PostVisibility.PUBLIC), secret = write(a, PostVisibility.PRIVATE);
        Report r = reportPost(b, p);
        assertThat(r.getSnapshot()).contains("제목").contains("나쁜 내용");
        assertThat(r.getTargetUserId()).isEqualTo(a.getId());
        assertThat(r.getLink()).isEqualTo(p.link());
        assertThatThrownBy(() -> reportPost(b, p)).hasMessageContaining("이미 신고했어요");
        assertThatThrownBy(() -> reportPost(a, p)).hasMessageContaining("내가 쓴 것");
        assertThatThrownBy(() -> reportPost(b, secret)).isInstanceOf(ReportNotFoundException.class);
        assertThatThrownBy(() -> reports.subject(b.getId(), ReportTarget.POST, "이상한값")).isInstanceOf(ReportNotFoundException.class);
        assertThatThrownBy(() -> reports.subject(b.getId(), ReportTarget.COMMENT, "x")).isInstanceOf(ReportNotFoundException.class);
        assertThatThrownBy(() -> reports.report(b.getId(), ReportTarget.USER, a.getPublicId(), ReportReason.SPAM, "가".repeat(501)))
                .hasMessageContaining("500자");
        assertThat(notifications.latest(a.getId())).as("신고된 사람에게는 알리지 않음").isEmpty();
    }

    @Test
    void 채팅은_그_방_사람만_신고하고_개인_채팅은_그_메시지만_남는다() {
        User a = user("글쓴이"), b = user("신고자"), out = user("남");
        Gathering g = gathering(a, b);
        long chatId = chat.send(g.getId(), a.getId(), "나쁜 채팅").id();
        assertThatThrownBy(() -> reports.subject(out.getId(), ReportTarget.CHAT, "" + chatId)).isInstanceOf(ReportNotFoundException.class);
        reports.report(b.getId(), ReportTarget.CHAT, "" + chatId, ReportReason.ABUSE, null);
        assertThat(last(b).getSnapshot()).isEqualTo("나쁜 채팅");

        friends.request(a.getId(), id(b));
        friends.accept(b.getId(), id(a));
        DmRoom room = dm.openWith(a.getId(), id(b));
        UUID rid = UUID.fromString(room.getPublicId());
        dm.send(b.getId(), rid, "비밀 이야기");
        long dmId = dm.send(a.getId(), rid, "나쁜 개인 채팅").id();
        assertThatThrownBy(() -> reports.subject(out.getId(), ReportTarget.DM, "" + dmId)).isInstanceOf(ReportNotFoundException.class);
        reports.report(b.getId(), ReportTarget.DM, "" + dmId, ReportReason.SEXUAL, null);
        Report r = last(b);
        assertThat(r.getSnapshot()).isEqualTo("나쁜 개인 채팅");
        reports.remove(admin.getId(), r.getId());
        assertThat(dm.history(b.getId(), rid, null)).extracting(m -> m.content()).containsExactly("비밀 이야기", "");
    }

    @Test
    void 관리자가_아니면_아무것도_할_수_없다() throws Exception {
        User a = user("글쓴이"), b = user("신고자");
        Report r = reportPost(b, write(a, PostVisibility.PUBLIC));
        assertThatThrownBy(() -> reports.rows(b.getId(), ReportStatus.OPEN, 0)).isInstanceOf(ReportNotFoundException.class);
        assertThatThrownBy(() -> reports.remove(b.getId(), r.getId())).isInstanceOf(ReportNotFoundException.class);
        assertThatThrownBy(() -> reports.suspend(b.getId(), r.getId(), 7, false)).isInstanceOf(ReportNotFoundException.class);
        assertThatThrownBy(() -> reports.lift(b.getId(), id(a))).isInstanceOf(ReportNotFoundException.class);
        mvc.perform(get("/admin/reports")).andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(get("/admin/reports").with(as(b))).andExpect(status().isNotFound());
        mvc.perform(post("/admin/reports/" + r.getId() + "/remove").with(as(b)).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(get("/friends").with(as(b))).andExpect(content().string(not(containsString("/admin/reports"))));
        mvc.perform(get("/friends").with(as(admin))).andExpect(content().string(containsString("/admin/reports")));
        ReflectionTestUtils.setField(adminService, "admins", Set.of());
        assertThat(adminService.isAdmin(admin.getId())).isFalse();
    }

    @Test
    void 내용을_지우면_같은_신고가_모두_닫히고_쓴_사람과_신고자에게_알린다() {
        User a = user("글쓴이"), b = user("신고자"), c = user("신고자2");
        Post p = write(a, PostVisibility.PUBLIC);
        Report r1 = reportPost(b, p), r2 = reportPost(c, p);
        reports.remove(admin.getId(), r1.getId());
        assertThatThrownBy(() -> posts.detail(null, UUID.fromString(p.getPublicId()))).isInstanceOf(PostNotFoundException.class);
        assertThat(repository.findById(r2.getId()).orElseThrow().getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(repository.findById(r1.getId()).orElseThrow().getAction()).isEqualTo("내용 지움");
        assertThat(notifications.latest(a.getId())).extracting(n -> n.text()).containsExactly("운영 규칙에 따라 지워졌어요");
        assertThat(notifications.latest(a.getId()).get(0).detail()).contains("욕설");
        assertThat(notifications.latest(b.getId()).get(0).detail()).contains("조치");
        assertThat(notifications.latest(c.getId())).hasSize(1);
        assertThatThrownBy(() -> reports.remove(admin.getId(), r1.getId())).hasMessageContaining("이미 처리한");
    }

    @Test
    void 이미_지운_글을_처리해도_괜찮고_문제없음도_알린다() {
        User a = user("글쓴이"), b = user("신고자");
        Post p = write(a, PostVisibility.PUBLIC);
        Report r = reportPost(b, p);
        posts.delete(a.getId(), UUID.fromString(p.getPublicId()));
        reports.remove(admin.getId(), r.getId());
        assertThat(notifications.latest(a.getId())).as("지울 것이 없었으면 알리지 않음").isEmpty();
        Report q = reportPost(b, write(a, PostVisibility.PUBLIC));
        reports.dismiss(admin.getId(), q.getId());
        assertThat(notifications.latest(b.getId()).get(0).detail()).contains("위반은 아니었어요");
        assertThat(repository.findById(q.getId()).orElseThrow().getStatus()).isEqualTo(ReportStatus.DISMISSED);
    }

    @Test
    void 댓글_모임_채팅도_지울_수_있다() {
        User a = user("글쓴이"), b = user("신고자"), m = user("참여자");
        Post p = write(b, PostVisibility.PUBLIC);
        posts.comment(a.getId(), UUID.fromString(p.getPublicId()), "나쁜 댓글");
        Long commentId = posts.detail(b.getId(), UUID.fromString(p.getPublicId())).comments().get(0).id();
        reports.report(b.getId(), ReportTarget.COMMENT, "" + commentId, ReportReason.ABUSE, null);
        reports.remove(admin.getId(), last(b).getId());
        assertThat(posts.detail(b.getId(), UUID.fromString(p.getPublicId())).comments()).isEmpty();

        Gathering g = gathering(a, b, m);
        long chatId = chat.send(g.getId(), a.getId(), "나쁜 채팅").id();
        chat.pin(g.getId(), a.getId(), chatId);
        reports.report(b.getId(), ReportTarget.CHAT, "" + chatId, ReportReason.ABUSE, null);
        reports.remove(admin.getId(), last(b).getId());
        assertThat(chat.history(g.getId(), b.getId(), null).get(0).deleted()).isTrue();
        assertThat(chat.pinned(g.getId(), b.getId())).isNull();

        reports.report(b.getId(), ReportTarget.GATHERING, g.getPublicId(), ReportReason.SCAM, null);
        reports.remove(admin.getId(), last(b).getId());
        assertThat(gatheringRepository.findById(g.getId())).isEmpty();
        assertThat(notifications.latest(m.getId())).extracting(n -> n.detail()).containsExactly("참여한 모임이 지워졌어요.");
        assertThat(notifications.latest(m.getId()).get(0).title()).isEqualTo("신고 모임");
    }

    @Test
    void 정지되면_읽기만_되고_풀면_다시_된다() throws Exception {
        User a = user("글쓴이"), b = user("신고자");
        Post p = write(b, PostVisibility.PUBLIC);
        reports.report(b.getId(), ReportTarget.USER, a.getPublicId(), ReportReason.SCAM, null);
        Report r = last(b);
        assertThatThrownBy(() -> reports.remove(admin.getId(), r.getId())).hasMessageContaining("지울 내용이 없어요");
        assertThatThrownBy(() -> reports.suspend(admin.getId(), r.getId(), 5, false)).hasMessageContaining("기간");
        reports.suspend(admin.getId(), r.getId(), 7, false);
        assertThat(suspension.until(a.getId())).isAfter(Times.now().plusDays(6));
        assertThat(notifications.latest(a.getId()).get(0).text()).isEqualTo("이용이 정지됐어요");

        mvc.perform(get(p.link()).with(as(a))).andExpect(status().isOk());
        mvc.perform(post(p.link() + "/comments").param("content", "x").with(as(a)).with(csrf())).andExpect(redirectedUrl("/suspended"));
        mvc.perform(post("/api/users/" + b.getPublicId() + "/block").with(as(a)).with(csrf())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(SuspensionService.MESSAGE));
        mvc.perform(post("/api/notifications/read-all?upTo=1").with(as(a)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/suspended").with(as(a))).andExpect(content().string(containsString("읽기만 할 수 있어요")));
        mvc.perform(post("/logout").with(as(a)).with(csrf())).andExpect(redirectedUrlPattern("/**"));
        assertThat(posts.detail(b.getId(), UUID.fromString(p.getPublicId())).comments()).isEmpty();

        reports.report(b.getId(), ReportTarget.USER, a.getPublicId(), ReportReason.SPAM, null);
        reports.suspend(admin.getId(), last(b).getId(), 1, false);
        assertThat(suspension.until(a.getId())).as("더 짧은 정지로 줄지 않음").isAfter(Times.now().plusDays(6));
        reports.lift(admin.getId(), id(a));
        assertThat(suspension.isSuspended(a.getId())).isFalse();
        mvc.perform(post(p.link() + "/comments").param("content", "x").with(as(a)).with(csrf())).andExpect(redirectedUrl(p.link() + "#comments"));
    }

    @Test
    void 정지하면서_내용도_지울_수_있다() {
        User a = user("글쓴이"), b = user("신고자");
        Post p = write(a, PostVisibility.PUBLIC);
        Report r = reportPost(b, p);
        reports.suspend(admin.getId(), r.getId(), 1, true);
        assertThat(suspension.isSuspended(a.getId())).isTrue();
        assertThatThrownBy(() -> posts.detail(null, UUID.fromString(p.getPublicId()))).isInstanceOf(PostNotFoundException.class);
        assertThat(repository.findById(r.getId()).orElseThrow().getAction()).isEqualTo("이용 정지 1일, 내용 지움");
        assertThat(notifications.latest(a.getId())).extracting(n -> n.text())
                .containsExactlyInAnyOrder("운영 규칙에 따라 지워졌어요", "이용이 정지됐어요");
    }

    @Test
    void 관리자는_정지할_수_없고_탈퇴하면_신고자_이름이_남지_않는다() {
        User b = user("신고자"), a = user("글쓴이");
        reports.report(b.getId(), ReportTarget.USER, admin.getPublicId(), ReportReason.ABUSE, null);
        Report r = last(b);
        assertThatThrownBy(() -> reports.suspend(admin.getId(), r.getId(), 0, false)).hasMessageContaining("관리자는");
        users.withdraw(b.getId(), "abcd1234");
        assertThat(repository.findById(r.getId()).orElseThrow().getReporterId()).isNull();
        reports.dismiss(admin.getId(), r.getId());

        User c = user("신고자2");
        Report open = reportPost(c, write(a, PostVisibility.PUBLIC)), done = reportPost(c, write(a, PostVisibility.PUBLIC));
        reports.dismiss(admin.getId(), done.getId());
        users.withdraw(a.getId(), "abcd1234");
        assertThat(repository.findById(open.getId())).as("처리 전 신고는 남음").isPresent();
        assertThat(repository.findById(done.getId())).isEmpty();
        assertThatThrownBy(() -> reports.suspend(admin.getId(), open.getId(), 7, false)).hasMessageContaining("탈퇴한");
    }

    @Test
    void 하루_신고_수를_지킨다() {
        User b = user("신고자");
        for (int i = 0; i < ReportService.MAX_PER_DAY; i++) {
            reports.report(b.getId(), ReportTarget.USER, user("대상" + i).getPublicId(), ReportReason.SPAM, null);
        }
        assertThatThrownBy(() -> reports.report(b.getId(), ReportTarget.USER, user("더").getPublicId(), ReportReason.SPAM, null))
                .hasMessageContaining("하루에");
    }

    @Test
    void 화면() throws Exception {
        User a = user("글쓴이"), b = user("신고자");
        Post p = posts.create(a.getId(), new PostForm(PostCategory.PLACE, PostVisibility.PUBLIC, "제목", "<script>alert(1)</script>", null, "서울숲",
                null, null, null, List.of(), List.of()), null);
        String form = "/reports/new?type=POST&id=" + p.getPublicId();
        mvc.perform(get(form)).andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(get(form).with(as(b))).andExpect(status().isOk()).andExpect(content().string(containsString("&lt;script&gt;")));
        mvc.perform(get(form).with(as(a))).andExpect(content().string(containsString("내가 쓴 것은")));
        mvc.perform(get("/reports/new?type=POST&id=" + UUID.randomUUID()).with(as(b))).andExpect(status().isNotFound());
        mvc.perform(get("/reports/new?type=NOPE&id=1").with(as(b))).andExpect(status().isBadRequest());
        mvc.perform(post("/reports").param("type", "POST").param("id", p.getPublicId()).param("reason", "ABUSE").with(as(b))).andExpect(status().isForbidden());
        mvc.perform(post("/reports").param("type", "POST").param("id", p.getPublicId()).with(as(b)).with(csrf()))
                .andExpect(content().string(containsString("이유를 골라")));
        mvc.perform(post("/reports").param("type", "POST").param("id", p.getPublicId()).param("reason", "ABUSE").param("detail", "설명이에요").with(as(b)).with(csrf()))
                .andExpect(content().string(containsString("신고를 받았어요")));
        mvc.perform(get("/admin/reports").with(as(admin))).andExpect(status().isOk())
                .andExpect(content().string(containsString("설명이에요")))
                .andExpect(content().string(not(containsString("<script>alert"))));
        mvc.perform(post("/admin/reports/" + last(b).getId() + "/suspend").param("days", "0").with(as(admin)).with(csrf()))
                .andExpect(redirectedUrl("/admin/reports"));
        mvc.perform(get("/admin/reports?status=RESOLVED").with(as(admin))).andExpect(content().string(containsString("정지 중")));
        mvc.perform(get(p.link()).with(as(b))).andExpect(content().string(containsString("/reports/new?type=POST")));
        mvc.perform(get("/users/" + a.getPublicId()).with(as(b))).andExpect(content().string(containsString("/reports/new?type=USER")));
    }
}
