package com.example.nadeuri.notification;

import com.example.nadeuri.chat.dto.ChatMessageView;
import com.example.nadeuri.chat.service.ChatService;
import com.example.nadeuri.gathering.domain.ActivityTag;
import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.gathering.dto.GatheringCreateRequest;
import com.example.nadeuri.gathering.service.GatheringService;
import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.notification.dto.UnreadRoom;
import com.example.nadeuri.notification.service.UnreadService;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.dto.SignUpRequest;
import com.example.nadeuri.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 안 읽은 메시지: 세는 규칙, 읽음 처리, 화면에 배지 자리 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class UnreadTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ChatService chat;
    @Autowired UnreadService unread;
    @Autowired GatheringService gatherings;
    @Autowired UserService users;

    private User user(String nickname) {
        String username = "n" + (System.nanoTime() % 1_000_000_000L) + SEQ.incrementAndGet();
        return users.signUp(new SignUpRequest(username, "abcd1234", "abcd1234", nickname));
    }

    private Gathering gathering(User host) {
        return gatherings.create(GatheringCreateRequest.of("알림 모임", null, ActivityTag.WALK, "장소",
                37.5, 127.0, Times.now().plusDays(1), 120, 10), host.getId());
    }

    private long count(User u) {
        return unread.rooms(u.getId()).stream().mapToLong(UnreadRoom::count).sum();
    }

    @Test
    void 남이_보낸_읽지_않은_메시지만_센다() {
        User host = user("주최");
        User a = user("참여자");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), a.getId());
        chat.send(g.getId(), a.getId(), "내가 보낸 글");
        ChatMessageView first = chat.send(g.getId(), host.getId(), "하나");
        ChatMessageView second = chat.send(g.getId(), host.getId(), "둘");

        UnreadRoom room = unread.rooms(a.getId()).get(0);
        assertThat(room.gatheringId()).isEqualTo(g.getPublicId());
        assertThat(room.title()).isEqualTo("알림 모임");
        assertThat(room.count()).isEqualTo(2);
        assertThat(room.mentioned()).isFalse();
        assertThat(room.lastNickname()).isEqualTo("주최");
        assertThat(room.lastContent()).isEqualTo("둘");

        assertThat(chat.markRead(g.getId(), a.getId(), first.id())).isTrue();
        assertThat(count(a)).isEqualTo(1);
        chat.delete(g.getId(), host.getId(), second.id());
        assertThat(count(a)).as("지운 메시지는 세지 않음").isZero();
        assertThat(count(host)).as("주최자는 참여자의 글을 안 읽음").isEqualTo(1);
    }

    @Test
    void 참여하기_전_대화는_안_읽은_것으로_세지_않는다() {
        User host = user("주최");
        User late = user("늦은사람");
        Gathering g = gathering(host);
        chat.send(g.getId(), host.getId(), "옛날 이야기");
        gatherings.join(g.getId(), late.getId());
        assertThat(unread.rooms(late.getId())).isEmpty();
        chat.send(g.getId(), host.getId(), "환영해요");
        assertThat(count(late)).isEqualTo(1);

        // 참여를 취소하면 더 이상 보이지 않는다
        gatherings.leave(g.getId(), late.getId());
        assertThat(unread.rooms(late.getId())).isEmpty();
    }

    @Test
    void 읽은_위치는_뒤로_가지_않고_아직_없는_메시지를_미리_읽을_수_없다() {
        User host = user("주최");
        User a = user("참여자");
        User outsider = user("구경꾼");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), a.getId());
        ChatMessageView first = chat.send(g.getId(), host.getId(), "하나");
        ChatMessageView second = chat.send(g.getId(), host.getId(), "둘");

        assertThat(chat.markRead(g.getId(), a.getId(), Long.MAX_VALUE)).isTrue();
        assertThat(chat.readId(g.getId(), a.getId())).isEqualTo(second.id());
        assertThat(chat.markRead(g.getId(), a.getId(), first.id())).isFalse();
        assertThat(chat.markRead(g.getId(), a.getId(), -1)).isFalse();
        assertThat(chat.readId(g.getId(), a.getId())).isEqualTo(second.id());
        assertThat(chat.markRead(g.getId(), outsider.getId(), second.id())).isFalse();
        chat.send(g.getId(), host.getId(), "셋");
        assertThat(count(a)).isEqualTo(1);
    }

    @Test
    void 나를_부른_방은_표시하고_맨_앞에_둔다() {
        User host = user("주최");
        User a = user("참여자");
        Gathering called = gathering(host);
        Gathering other = gathering(host);
        gatherings.join(called.getId(), a.getId());
        gatherings.join(other.getId(), a.getId());
        chat.send(called.getId(), host.getId(), "@참여자 봐 주세요");
        chat.send(called.getId(), host.getId(), "그냥 글");
        chat.send(other.getId(), host.getId(), "더 최근 글");

        List<UnreadRoom> rooms = unread.rooms(a.getId());
        assertThat(rooms).extracting(UnreadRoom::gatheringId).containsExactly(called.getPublicId(), other.getPublicId());
        assertThat(rooms).extracting(UnreadRoom::mentioned).containsExactly(true, false);
        assertThat(rooms).extracting(UnreadRoom::count).containsExactly(2L, 1L);
    }

    @Test
    void 로그인한_화면에만_종이_있고_채팅방에는_읽은_위치가_있다() throws Exception {
        User host = user("주최");
        User a = user("참여자");
        Gathering g = gathering(host);
        gatherings.join(g.getId(), a.getId());
        ChatMessageView m = chat.send(g.getId(), host.getId(), "하나");
        chat.markRead(g.getId(), a.getId(), m.id());
        var login = oauth2Login().oauth2User(new LoginUser(a.getId(), a.getNickname(), null));

        mvc.perform(get("/")).andExpect(content().string(not(containsString("notifyBtn"))));
        mvc.perform(get("/me/gatherings").with(login)).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"notifyBtn\"")))
                .andExpect(content().string(containsString("data-unread-room=\"" + g.getPublicId() + "\"")));
        mvc.perform(get("/gatherings/" + g.getPublicId() + "/chat").with(login)).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-read-id=\"" + m.id() + "\"")));
    }
}
