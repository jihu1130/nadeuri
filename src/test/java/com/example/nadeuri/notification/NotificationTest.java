package com.example.nadeuri.notification;

import com.example.nadeuri.gathering.domain.ActivityTag;
import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.gathering.domain.Participant;
import com.example.nadeuri.gathering.dto.GatheringCreateRequest;
import com.example.nadeuri.gathering.repository.GatheringRepository;
import com.example.nadeuri.gathering.repository.ParticipantRepository;
import com.example.nadeuri.gathering.service.GatheringService;
import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.notification.dto.NotificationView;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.review.dto.ReviewRequest;
import com.example.nadeuri.review.service.ReviewService;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.dto.SignUpRequest;
import com.example.nadeuri.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 알림창 소식: 누구에게 무엇이 가는지, 읽음·지우기, 정리 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class NotificationTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired NotificationService notifications;
    @Autowired GatheringService gatherings;
    @Autowired GatheringRepository gatheringRepository;
    @Autowired ParticipantRepository participants;
    @Autowired ReviewService reviews;
    @Autowired UserService users;

    private User user(String nickname) {
        String username = "t" + (System.nanoTime() % 1_000_000_000L) + SEQ.incrementAndGet();
        return users.signUp(new SignUpRequest(username, "abcd1234", "abcd1234", nickname));
    }

    private static final LocalDateTime START = Times.now().plusDays(2).withSecond(0).withNano(0);

    private static GatheringCreateRequest request(String title, String place, LocalDateTime start, int max) {
        return GatheringCreateRequest.of(title, null, ActivityTag.WALK, place, 37.5, 127.0, start, 120, max);
    }

    private Gathering gathering(User host) {
        return gatherings.create(request("소식 모임", "공원", START, 10), host.getId());
    }

    private Gathering ended(User host, User... members) {
        LocalDateTime now = Times.now();
        Gathering g = gatheringRepository.save(new Gathering("끝난 모임", null, ActivityTag.WALK, "공원", 37.5, 127.0,
                now.minusHours(3), now.minusHours(1), 10));
        participants.save(new Participant(g.getId(), host.getId(), true));
        for (User m : members) participants.save(new Participant(g.getId(), m.getId(), false));
        return g;
    }

    private List<NotificationView> of(User u) {
        return notifications.latest(u.getId());
    }

    @Test
    void 참여와_취소는_모임장에게만_가고_되풀이하면_하나만_남는다() {
        User host = user("주최");
        User a = user("가람");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), a.getId());

        NotificationView n = of(host).get(0);
        assertThat(n.text()).isEqualTo("가람님이 참여했어요");
        assertThat(n.title()).isEqualTo("소식 모임");
        assertThat(n.url()).isEqualTo("/gatherings/" + g.getPublicId());
        assertThat(n.read()).isFalse();
        assertThat(of(a)).isEmpty();

        gatherings.leave(g.getId(), a.getId());
        gatherings.join(g.getId(), a.getId());
        gatherings.leave(g.getId(), a.getId());
        assertThat(of(host)).extracting(NotificationView::text).containsExactly("가람님이 참여를 취소했어요");

        notifications.read(host.getId(), of(host).get(0).id());
        gatherings.join(g.getId(), a.getId());
        assertThat(of(host)).as("읽은 소식은 그대로 두고 새로 쌓임").hasSize(2);
    }

    @Test
    void 참여에_실패하면_소식도_남지_않는다() {
        User host = user("주최");
        Gathering g = gatherings.create(request("작은 모임", "공원", START, 2), host.getId());
        gatherings.join(g.getId(), user("가람").getId());
        User late = user("늦은사람");
        assertThatThrownBy(() -> gatherings.join(g.getId(), late.getId())).isInstanceOf(IllegalStateException.class);
        assertThat(of(host)).hasSize(1);
    }

    @Test
    void 시간이나_장소가_바뀌면_참여자에게_무엇이_바뀌었는지_알린다() {
        User host = user("주최");
        User a = user("가람");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), a.getId());

        gatherings.update(g.getId(), host.getId(), request("새 이름", "공원", START, 8));
        assertThat(of(a)).as("이름·정원만 바뀌면 알리지 않음").isEmpty();

        gatherings.update(g.getId(), host.getId(), request("새 이름", "호수", START.plusHours(1), 8));
        NotificationView n = of(a).get(0);
        assertThat(n.title()).isEqualTo("새 이름");
        assertThat(n.detail()).contains("시작 ").contains(" → ").contains("장소 공원 → 호수");
        assertThat(of(host)).extracting(NotificationView::text).as("바꾼 사람에게는 안 감")
                .containsExactly("가람님이 참여했어요");
    }

    @Test
    void 장소_이름이_아주_길어도_저장된다() {
        User host = user("주최");
        User a = user("가람");
        Gathering g = gatherings.create(request("긴 장소", "가".repeat(255), START, 10), host.getId());
        gatherings.join(g.getId(), a.getId());
        gatherings.update(g.getId(), host.getId(), request("긴 장소", "나".repeat(255), START.plusHours(1), 10));
        assertThat(of(a).get(0).detail()).hasSizeLessThanOrEqualTo(300);
    }

    @Test
    void 모임장을_넘기면_새_모임장에게_알린다() {
        User host = user("주최");
        User a = user("가람");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), a.getId());
        gatherings.transferHost(g.getId(), host.getId(), a.getPublicId());
        assertThat(of(a)).extracting(NotificationView::text)
                .containsExactly("주최님이 모임장을 넘겼어요. 이제 내가 모임장이에요");
    }

    @Test
    void 새_후기는_모임장에게_가고_고치면_다시_가지_않으며_지우면_사라진다() {
        User host = user("주최");
        User a = user("가람");
        Gathering g = ended(host, a);
        reviews.write(g, host.getId(), new ReviewRequest(5, null));
        assertThat(of(host)).as("내가 쓴 후기는 알리지 않음").isEmpty();

        reviews.write(g, a.getId(), new ReviewRequest(4, "좋았어요"));
        reviews.write(g, a.getId(), new ReviewRequest(3, "고침"));
        assertThat(of(host)).hasSize(1);
        assertThat(of(host).get(0).detail()).isEqualTo("★★★★");
        assertThat(of(host).get(0).url()).endsWith("#reviews");

        reviews.deleteMine(g, a.getId());
        assertThat(of(host)).isEmpty();
    }

    @Test
    void 모임장이_탈퇴해서_모임이_없어지면_참여자에게_알리고_이름은_남지_않는다() {
        User host = user("주최");
        User a = user("가람");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), a.getId());
        gatherings.update(g.getId(), host.getId(), request("소식 모임", "호수", START, 10));

        users.withdraw(host.getId(), "abcd1234");

        assertThat(of(a)).hasSize(1);   // 없어진 모임의 예전 소식은 지워짐
        assertThat(of(a).get(0).text()).isEqualTo("모임장이 모임을 없앴어요");
        assertThat(of(a).get(0).title()).isEqualTo("소식 모임");
        assertThat(of(a).get(0).url()).isNull();
        assertThat(of(host)).isEmpty();
    }

    @Test
    void 참여자가_탈퇴하면_모임장에게_이름_없이_알린다() {
        User host = user("주최");
        User a = user("가람");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), a.getId());
        users.withdraw(a.getId(), "abcd1234");
        assertThat(of(host)).extracting(NotificationView::text).containsExactly("탈퇴한 회원이 참여를 취소했어요");
    }

    @Test
    void 읽음과_지우기는_내_소식에만_되고_아직_못_본_소식은_건드리지_않는다() throws Exception {
        User host = user("주최");
        User other = user("남");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), user("하나").getId());
        gatherings.join(g.getId(), user("둘").getId());
        long second = of(host).get(0).id(), first = of(host).get(1).id();
        var asHost = oauth2Login().oauth2User(new LoginUser(host.getId(), "주최", null));
        var asOther = oauth2Login().oauth2User(new LoginUser(other.getId(), "남", null));

        mvc.perform(post("/api/notifications/" + first + "/read").with(csrf())).andExpect(status().is(org.hamcrest.Matchers.not(204)));
        mvc.perform(post("/api/notifications/" + first + "/read").with(asHost)).andExpect(status().isForbidden());   // CSRF 없음
        mvc.perform(post("/api/notifications/" + first + "/read").with(asOther).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post("/api/notifications/delete-all?upTo=" + second).with(asOther).with(csrf())).andExpect(status().isNoContent());
        assertThat(notifications.unreadCount(host.getId())).as("남은 내 소식을 못 바꿈").isEqualTo(2);

        mvc.perform(post("/api/notifications/read-all?upTo=" + first).with(asHost).with(csrf())).andExpect(status().isNoContent());
        assertThat(notifications.unreadCount(host.getId())).isEqualTo(1);
        mvc.perform(post("/api/notifications/delete-all?upTo=" + first).with(asHost).with(csrf())).andExpect(status().isNoContent());
        assertThat(of(host)).extracting(NotificationView::id).containsExactly(second);
        mvc.perform(post("/api/notifications/" + second + "/delete").with(asHost).with(csrf())).andExpect(status().isNoContent());
        assertThat(of(host)).isEmpty();
    }
}
