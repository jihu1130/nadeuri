package com.example.nadeuri.chat;

import com.example.nadeuri.chat.dto.ChatMemberView;
import com.example.nadeuri.chat.dto.ChatMessageView;
import com.example.nadeuri.chat.exception.NotParticipantException;
import com.example.nadeuri.chat.service.ChatService;
import com.example.nadeuri.gathering.domain.ActivityTag;
import com.example.nadeuri.gathering.domain.ChatNotify;
import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.gathering.dto.GatheringCreateRequest;
import com.example.nadeuri.gathering.service.GatheringService;
import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.notification.dto.UnreadRoom;
import com.example.nadeuri.notification.service.UnreadService;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.dto.SignUpRequest;
import com.example.nadeuri.user.repository.UserBlockRepository;
import com.example.nadeuri.user.service.UserBlockService;
import com.example.nadeuri.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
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

/** 채팅방 설정: 사용자 차단, 방별 알림 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class ChatSettingTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ChatService chat;
    @Autowired UnreadService unread;
    @Autowired GatheringService gatherings;
    @Autowired UserService users;
    @Autowired UserBlockService blocks;
    @Autowired UserBlockRepository blockRepository;

    private User user(String nickname) {
        String username = "s" + (System.nanoTime() % 1_000_000_000L) + SEQ.incrementAndGet();
        return users.signUp(new SignUpRequest(username, "abcd1234", "abcd1234", nickname));
    }

    private Gathering gathering(User host, User... members) {
        Gathering g = gatherings.create(GatheringCreateRequest.of("설정 모임", null, ActivityTag.WALK, "장소",
                37.5, 127.0, Times.now().plusDays(2), 120, 10), host.getId());
        for (User m : members) gatherings.join(g.getId(), m.getId());
        return g;
    }

    private static UUID id(User u) {
        return UUID.fromString(u.getPublicId());
    }

    private static RequestPostProcessor as(User u) {
        return oauth2Login().oauth2User(new LoginUser(u.getId(), u.getNickname(), null));
    }

    private List<String> texts(Gathering g, User u) {
        return chat.history(g.getId(), u.getId(), null).stream().map(ChatMessageView::content).toList();
    }

    @Test
    void 차단한_사람의_메시지는_나에게만_보이지_않고_풀면_다시_보인다() {
        User me = user("나"), bad = user("차단될사람"), other = user("다른사람");
        Gathering g = gathering(me, bad, other);
        chat.send(g.getId(), bad.getId(), "가려질 글");
        chat.send(g.getId(), other.getId(), "보이는 글");
        ChatMessageView mine = chat.send(g.getId(), me.getId(), "내 글");

        blocks.block(me.getId(), id(bad));
        blocks.block(me.getId(), id(bad));   // 두 번 눌러도 괜찮음

        assertThat(texts(g, me)).containsExactly("보이는 글", "내 글");
        assertThat(texts(g, other)).hasSize(3);
        assertThat(texts(g, bad)).as("상대는 내 글을 계속 봄").hasSize(3);
        chat.send(g.getId(), bad.getId(), "새 글");
        assertThat(chat.since(g.getId(), me.getId(), mine.id())).as("다시 연결해도 안 옴").isEmpty();
        assertThat(chat.memberViews(g.getId(), me.getId()).stream().filter(ChatMemberView::blocked))
                .extracting(ChatMemberView::userId).containsExactly(bad.getPublicId());
        assertThat(chat.memberViews(g.getId(), bad.getId())).as("상대는 차단된 줄 모름").noneMatch(ChatMemberView::blocked);

        blocks.unblock(me.getId(), id(bad));
        assertThat(texts(g, me)).containsExactly("가려질 글", "보이는 글", "내 글", "새 글");
    }

    @Test
    void 차단한_사람의_글은_쪽수를_차지하지_않는다() {
        User me = user("나"), bad = user("차단될사람");
        Gathering g = gathering(me, bad);
        chat.send(g.getId(), me.getId(), "맨 처음");
        for (int i = 0; i < 60; i++) chat.send(g.getId(), bad.getId(), "도배 " + i);
        blocks.block(me.getId(), id(bad));
        assertThat(texts(g, me)).containsExactly("맨 처음");
    }

    @Test
    void 차단한_사람의_글은_안_읽음과_멘션으로_세지_않고_수정_기록도_볼_수_없다() {
        User me = user("나는나"), bad = user("차단될사람"), other = user("다른사람");
        Gathering g = gathering(me, bad, other);
        ChatMessageView m = chat.send(g.getId(), bad.getId(), "@나는나 이봐요");
        chat.edit(g.getId(), bad.getId(), m.id(), "@나는나 이봐요!!");
        chat.send(g.getId(), other.getId(), "안녕");
        assertThat(unread.rooms(me.getId()).get(0).mentioned()).isTrue();

        blocks.block(me.getId(), id(bad));
        UnreadRoom room = unread.rooms(me.getId()).get(0);
        assertThat(room.count()).isEqualTo(1);
        assertThat(room.mentioned()).isFalse();
        assertThat(room.lastContent()).isEqualTo("안녕");
        assertThatThrownBy(() -> chat.revisions(g.getId(), me.getId(), m.id())).isInstanceOf(IllegalArgumentException.class);
        assertThat(chat.revisions(g.getId(), other.getId(), m.id())).hasSize(2);
    }

    @Test
    void 나를_차단할_수_없고_탈퇴하면_양쪽_기록이_지워진다() {
        User me = user("나"), a = user("가"), b = user("나나");
        assertThatThrownBy(() -> blocks.block(me.getId(), id(me))).isInstanceOf(IllegalArgumentException.class);
        blocks.block(a.getId(), id(b));
        blocks.block(b.getId(), id(a));
        users.withdraw(a.getId(), "abcd1234");
        assertThat(blockRepository.findBlockedIds(a.getId())).isEmpty();
        assertThat(blockRepository.findBlockedIds(b.getId())).isEmpty();
        assertThat(blocks.blockedUsers(b.getId())).isEmpty();
    }

    @Test
    void 방별_알림에_따라_종에_넣을_수가_달라진다() {
        User me = user("나는나"), host = user("주최");
        Gathering g = gathering(host, me);
        chat.send(g.getId(), host.getId(), "하나");
        chat.send(g.getId(), host.getId(), "@나는나 둘");
        assertThat(unread.rooms(me.getId()).get(0).alertCount()).isEqualTo(2);

        chat.changeNotify(g.getId(), me.getId(), ChatNotify.MENTIONS);
        assertThat(unread.rooms(me.getId()).get(0).alertCount()).isEqualTo(1);
        chat.changeNotify(g.getId(), me.getId(), ChatNotify.OFF);
        UnreadRoom room = unread.rooms(me.getId()).get(0);
        assertThat(room.alertCount()).isZero();
        assertThat(room.count()).as("안 읽은 수는 그대로").isEqualTo(2);
        assertThat(chat.notifyLevel(g.getId(), host.getId())).as("내 설정만 바뀜").isEqualTo(ChatNotify.ALL);
        assertThat(ChatNotify.MENTIONS.alerts(true)).isTrue();
        assertThat(ChatNotify.MENTIONS.alerts(false)).isFalse();
        assertThat(ChatNotify.OFF.alerts(true)).isFalse();

        User outsider = user("구경꾼");
        assertThatThrownBy(() -> chat.changeNotify(g.getId(), outsider.getId(), ChatNotify.OFF))
                .isInstanceOf(NotParticipantException.class);
    }

    @Test
    void 설정_API는_로그인과_CSRF가_필요하고_참여자만_바꾼다() throws Exception {
        User me = user("나"), host = user("주최"), outsider = user("구경꾼");
        Gathering g = gathering(host, me);
        String notify = "/api/gatherings/" + g.getPublicId() + "/chat/notify?level=";
        mvc.perform(post(notify + "OFF").with(as(me))).andExpect(status().isForbidden());
        mvc.perform(post(notify + "OFF").with(as(outsider)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(notify + "NOPE").with(as(me)).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(post(notify + "OFF").with(as(me)).with(csrf())).andExpect(status().isNoContent());
        assertThat(chat.notifyLevel(g.getId(), me.getId())).isEqualTo(ChatNotify.OFF);

        String block = "/api/users/" + host.getPublicId() + "/block";
        mvc.perform(post(block).with(csrf())).andExpect(status().is(not(204)));
        mvc.perform(post(block).with(as(me))).andExpect(status().isForbidden());
        mvc.perform(post("/api/users/" + me.getPublicId() + "/block").with(as(me)).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(post("/api/users/" + UUID.randomUUID() + "/block").with(as(me)).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post(block).with(as(me)).with(csrf())).andExpect(status().isNoContent());
        assertThat(blocks.isBlocked(me.getId(), host.getId())).isTrue();

        // 화면: 프로필과 프로필 설정에서 풀 수 있다
        mvc.perform(get("/users/" + host.getPublicId()).with(as(me))).andExpect(status().isOk())
                .andExpect(content().string(containsString("차단 해제")));
        mvc.perform(get("/me/profile").with(as(me))).andExpect(status().isOk())
                .andExpect(content().string(containsString("/users/" + host.getPublicId() + "/unblock")));
        mvc.perform(post("/users/" + host.getPublicId() + "/unblock").param("from", "settings").with(as(me)).with(csrf()))
                .andExpect(redirectedUrl("/me/profile#blocks"));
        assertThat(blocks.isBlocked(me.getId(), host.getId())).isFalse();
        mvc.perform(get("/users/" + me.getPublicId()).with(as(me)))
                .andExpect(content().string(not(containsString("/block\""))));
    }

    @Test
    void 메시지_고정은_모임장만_하고_방마다_하나다() throws Exception {
        User host = user("주최"), a = user("참여자"), outsider = user("구경꾼");
        Gathering g = gathering(host, a), other = gathering(a);
        ChatMessageView first = chat.send(g.getId(), a.getId(), "장소는 정문이에요");
        ChatMessageView second = chat.send(g.getId(), host.getId(), "3시에 만나요");
        ChatMessageView elsewhere = chat.send(other.getId(), a.getId(), "다른 방");

        assertThat(chat.pinned(g.getId(), a.getId())).isNull();
        assertThatThrownBy(() -> chat.pin(g.getId(), a.getId(), first.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("모임장만");
        assertThatThrownBy(() -> chat.pin(g.getId(), host.getId(), elsewhere.id())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> chat.pin(g.getId(), outsider.getId(), first.id())).isInstanceOf(NotParticipantException.class);

        chat.pin(g.getId(), host.getId(), first.id());
        assertThat(chat.pinned(g.getId(), a.getId()).content()).isEqualTo("장소는 정문이에요");
        chat.edit(g.getId(), a.getId(), first.id(), "장소는 후문이에요");
        assertThat(chat.pinned(g.getId(), a.getId()).content()).as("고치면 같이 바뀜").isEqualTo("장소는 후문이에요");
        chat.pin(g.getId(), host.getId(), second.id());
        assertThat(chat.pinned(g.getId(), a.getId()).id()).isEqualTo(second.id());

        String url = "/api/gatherings/" + g.getPublicId() + "/chat/pinned";
        mvc.perform(get(url).with(as(a))).andExpect(status().isOk()).andExpect(jsonPath("$.content").value("3시에 만나요"));
        mvc.perform(get(url).with(as(outsider))).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isForbidden());

        assertThatThrownBy(() -> chat.unpin(g.getId(), a.getId())).isInstanceOf(IllegalArgumentException.class);
        chat.unpin(g.getId(), host.getId());
        mvc.perform(get(url).with(as(a))).andExpect(status().isNoContent());
    }

    @Test
    void 고정한_메시지를_지우면_풀리고_다른_메시지를_지우면_그대로다() {
        User host = user("주최");
        Gathering g = gathering(host);
        ChatMessageView one = chat.send(g.getId(), host.getId(), "하나");
        ChatMessageView two = chat.send(g.getId(), host.getId(), "둘");
        chat.pin(g.getId(), host.getId(), one.id());
        chat.delete(g.getId(), host.getId(), two.id());
        assertThat(chat.pinned(g.getId(), host.getId()).id()).isEqualTo(one.id());
        chat.delete(g.getId(), host.getId(), one.id());
        assertThat(chat.pinned(g.getId(), host.getId())).isNull();
        assertThatThrownBy(() -> chat.pin(g.getId(), host.getId(), one.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("삭제된");
    }

    @Test
    void 모임장을_넘기면_새_모임장이_고정하고_차단한_사람의_고정_글은_보이지_않는다() {
        User host = user("주최"), a = user("참여자"), b = user("다른사람");
        Gathering g = gathering(host, a, b);
        ChatMessageView m = chat.send(g.getId(), host.getId(), "공지");
        gatherings.transferHost(g.getId(), host.getId(), a.getPublicId());
        assertThatThrownBy(() -> chat.pin(g.getId(), host.getId(), m.id())).isInstanceOf(IllegalArgumentException.class);
        chat.pin(g.getId(), a.getId(), m.id());
        blocks.block(b.getId(), id(host));
        assertThat(chat.pinned(g.getId(), b.getId())).isNull();
        assertThat(chat.pinned(g.getId(), a.getId())).isNotNull();
    }

    @Test
    void 채팅방에는_설정_창이_있고_나가기는_없다() throws Exception {
        User me = user("나"), host = user("주최");
        Gathering g = gathering(host, me);
        mvc.perform(get("/gatherings/" + g.getPublicId() + "/chat").with(as(me))).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"chatSettings\"")))
                .andExpect(content().string(containsString("나를 부를 때만")))
                .andExpect(content().string(not(containsString("나가기"))));
    }
}
