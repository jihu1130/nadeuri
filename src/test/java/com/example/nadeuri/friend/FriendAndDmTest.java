package com.example.nadeuri.friend;

import com.example.nadeuri.dm.domain.DmRoom;
import com.example.nadeuri.dm.dto.DmMessageView;
import com.example.nadeuri.dm.exception.DmRoomNotFoundException;
import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.friend.domain.FriendState;
import com.example.nadeuri.friend.service.FriendService;
import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.notification.service.UnreadService;
import com.example.nadeuri.user.domain.DmPolicy;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.dto.SignUpRequest;
import com.example.nadeuri.user.service.UserBlockService;
import com.example.nadeuri.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 친구와 개인 채팅 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class FriendAndDmTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired FriendService friends;
    @Autowired DmService dm;
    @Autowired UserService users;
    @Autowired UserBlockService blocks;
    @Autowired UnreadService unread;
    @Autowired NotificationService notifications;

    private User user(String nickname) {
        String username = "f" + (System.nanoTime() % 1_000_000_000L) + SEQ.incrementAndGet();
        return users.signUp(new SignUpRequest(username, "abcd1234", "abcd1234", nickname));
    }

    private static UUID id(User u) {
        return UUID.fromString(u.getPublicId());
    }

    private static UUID id(DmRoom r) {
        return UUID.fromString(r.getPublicId());
    }

    private static RequestPostProcessor as(User u) {
        return oauth2Login().oauth2User(new LoginUser(u.getId(), u.getNickname(), null));
    }

    private void befriend(User a, User b) {
        friends.request(a.getId(), id(b));
        friends.accept(b.getId(), id(a));
    }

    @Test
    void 요청하고_수락하면_친구가_되고_알림이_간다() {
        User a = user("가람"), b = user("나래");
        assertThat(friends.request(a.getId(), id(b))).isEqualTo(FriendState.SENT);
        assertThat(friends.request(a.getId(), id(b))).as("두 번 눌러도 그대로").isEqualTo(FriendState.SENT);
        assertThat(friends.state(b.getId(), a.getId())).isEqualTo(FriendState.RECEIVED);
        assertThat(notifications.latest(b.getId())).extracting(n -> n.text()).containsExactly("가람님이 친구 요청을 보냈어요");
        assertThat(notifications.latest(b.getId()).get(0).url()).isEqualTo("/friends");
        assertThatThrownBy(() -> friends.accept(a.getId(), id(b))).as("내 요청을 내가 수락할 수 없음").isInstanceOf(IllegalArgumentException.class);

        friends.accept(b.getId(), id(a));
        assertThat(friends.friends(a.getId())).extracting(User::getId).containsExactly(b.getId());
        assertThat(friends.friends(b.getId())).extracting(User::getId).containsExactly(a.getId());
        assertThat(notifications.latest(a.getId())).extracting(n -> n.text()).containsExactly("나래님이 친구 요청을 받아 줬어요");

        friends.remove(a.getId(), id(b));
        assertThat(friends.state(b.getId(), a.getId())).isEqualTo(FriendState.NONE);
    }

    @Test
    void 서로_요청하면_바로_친구가_되고_나에게는_요청할_수_없다() {
        User a = user("가람"), b = user("나래");
        friends.request(a.getId(), id(b));
        assertThat(friends.request(b.getId(), id(a))).isEqualTo(FriendState.FRIENDS);
        assertThatThrownBy(() -> friends.request(a.getId(), id(a))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 닉네임과_번호로_요청할_수_있다() {
        User a = user("가람"), b = user("별난이름" + SEQ.incrementAndGet());
        assertThat(friends.requestByHandle(a.getId(), " " + b.getNickname() + "#" + b.getTag() + " ")).isEqualTo(FriendState.SENT);
        assertThatThrownBy(() -> friends.requestByHandle(a.getId(), b.getNickname())).hasMessageContaining("번호 4자리");
        String wrong = b.getTag().equals("0000") ? "0001" : "0000";
        assertThatThrownBy(() -> friends.requestByHandle(a.getId(), b.getNickname() + "#" + wrong)).hasMessageContaining("찾지 못했어요");
    }

    @Test
    void 차단하면_친구가_끊기고_요청도_개인_채팅도_양쪽_모두_못한다() {
        User a = user("가람"), b = user("나래");
        befriend(a, b);
        DmRoom r = dm.openWith(a.getId(), id(b));
        dm.send(b.getId(), id(r), "안녕");
        blocks.block(a.getId(), id(b));
        assertThat(friends.state(a.getId(), b.getId())).isEqualTo(FriendState.NONE);
        assertThatThrownBy(() -> friends.request(b.getId(), id(a))).hasMessage(FriendService.UNAVAILABLE);
        assertThatThrownBy(() -> friends.request(a.getId(), id(b))).hasMessage(FriendService.UNAVAILABLE);
        assertThatThrownBy(() -> dm.send(b.getId(), id(r), "왜요")).hasMessage(DmService.UNAVAILABLE);
        assertThatThrownBy(() -> dm.send(a.getId(), id(r), "글")).hasMessage(DmService.UNAVAILABLE);
        assertThat(unread.rooms(a.getId())).as("차단한 사람의 글은 안 읽음에서 빠짐").isEmpty();
    }

    @Test
    void 개인_채팅은_설정에_따라_친구만_또는_누구나_보낼_수_있다() {
        User a = user("가람"), b = user("나래");
        assertThatThrownBy(() -> dm.openWith(a.getId(), id(b))).as("처음에는 친구만").hasMessage(DmService.UNAVAILABLE);
        users.changeDmPolicy(b.getId(), DmPolicy.ANYONE);
        DmRoom r = dm.openWith(a.getId(), id(b));
        assertThat(dm.openWith(b.getId(), id(a)).getId()).as("한 쌍에 방 하나").isEqualTo(r.getId());
        assertThatThrownBy(() -> dm.send(b.getId(), id(r), "먼저")).as("a는 친구만").hasMessage(DmService.UNAVAILABLE);
        dm.send(a.getId(), id(r), "안녕하세요");
        dm.send(b.getId(), id(r), "답장은 돼요");
        users.changeDmPolicy(b.getId(), DmPolicy.FRIENDS);
        assertThat(dm.canSend(a.getId(), b.getId())).as("b가 답장했으니 대화는 이어짐").isTrue();
    }

    @Test
    void 친구를_끊은_사람에게는_더_보낼_수_없다() {
        User a = user("가람"), b = user("나래");
        befriend(a, b);
        DmRoom r = dm.openWith(a.getId(), id(b));
        dm.send(a.getId(), id(r), "하나");
        dm.send(b.getId(), id(r), "둘");
        friends.remove(b.getId(), id(a));
        assertThatThrownBy(() -> dm.send(a.getId(), id(r), "셋")).hasMessage(DmService.UNAVAILABLE);
        assertThat(dm.history(a.getId(), id(r), null)).as("지난 대화는 남음").hasSize(2);
    }

    @Test
    void 메시지를_보내고_읽고_지운다() {
        User a = user("가람"), b = user("나래"), c = user("남");
        befriend(a, b);
        DmRoom r = dm.openWith(a.getId(), id(b));
        DmMessageView first = dm.send(a.getId(), id(r), "  하나 ");
        DmMessageView second = dm.send(a.getId(), id(r), "둘");
        assertThat(first.content()).isEqualTo("하나");
        assertThat(unread.rooms(b.getId()).get(0).count()).isEqualTo(2);
        assertThat(unread.rooms(b.getId()).get(0).url()).isEqualTo("/messages/" + r.getPublicId());
        assertThat(unread.rooms(a.getId())).isEmpty();
        dm.read(b.getId(), id(r), Long.MAX_VALUE);
        assertThat(unread.rooms(b.getId())).isEmpty();
        dm.send(a.getId(), id(r), "셋");
        assertThat(unread.rooms(b.getId()).get(0).count()).as("미리 읽을 수 없음").isEqualTo(1);

        assertThatThrownBy(() -> dm.delete(b.getId(), id(r), second.id())).isInstanceOf(IllegalArgumentException.class);
        dm.delete(a.getId(), id(r), second.id());
        assertThat(dm.history(b.getId(), id(r), null)).extracting(DmMessageView::content).containsExactly("하나", "", "셋");
        assertThat(dm.since(b.getId(), id(r), second.id())).extracting(DmMessageView::content).containsExactly("셋");
        assertThat(dm.list(b.getId())).extracting(x -> x.lastText()).containsExactly("셋");
        assertThatThrownBy(() -> dm.send(a.getId(), id(r), "  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dm.send(a.getId(), id(r), "가".repeat(501))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dm.history(c.getId(), id(r), null)).isInstanceOf(DmRoomNotFoundException.class);
        assertThatThrownBy(() -> dm.send(c.getId(), id(r), "끼어들기")).isInstanceOf(DmRoomNotFoundException.class);
    }

    @Test
    void 탈퇴하면_친구와_개인_채팅이_모두_사라진다() {
        User a = user("가람"), b = user("나래");
        befriend(a, b);
        DmRoom r = dm.openWith(a.getId(), id(b));
        dm.send(a.getId(), id(r), "안녕");
        users.withdraw(a.getId(), "abcd1234");
        assertThat(friends.friends(b.getId())).isEmpty();
        assertThat(dm.list(b.getId())).isEmpty();
        assertThatThrownBy(() -> dm.history(b.getId(), id(r), null)).isInstanceOf(DmRoomNotFoundException.class);
    }

    @Test
    void 화면과_API는_로그인한_본인만_쓴다() throws Exception {
        User a = user("가람"), b = user("나래"), c = user("남");
        befriend(a, b);
        DmRoom r = dm.openWith(a.getId(), id(b));
        String api = "/api/messages/" + r.getPublicId();
        mvc.perform(get("/friends")).andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(get("/friends").with(as(a))).andExpect(status().isOk()).andExpect(content().string(containsString("나래")));
        mvc.perform(get("/messages").with(as(a))).andExpect(status().isOk());
        mvc.perform(get("/messages/" + r.getPublicId()).with(as(a))).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-dm-room=\"" + r.getPublicId() + "\"")));
        mvc.perform(get("/messages/" + r.getPublicId()).with(as(c))).andExpect(status().isNotFound());
        mvc.perform(get(api)).andExpect(status().isNotFound());
        mvc.perform(get(api).with(as(c))).andExpect(status().isNotFound());
        mvc.perform(post(api).param("content", "x").with(as(a))).andExpect(status().isForbidden());   // CSRF
        mvc.perform(post(api).param("content", "x").with(as(c)).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post(api).param("content", " ").with(as(a)).with(csrf())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("메시지를 입력해 주세요."));
        mvc.perform(post(api).param("content", "<b>안녕</b>").with(as(a)).with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.senderId").value(a.getPublicId()));
        mvc.perform(get(api).with(as(b))).andExpect(status().isOk()).andExpect(jsonPath("$[0].content").value("<b>안녕</b>"));
        mvc.perform(get("/users/" + b.getPublicId()).with(as(a))).andExpect(content().string(containsString("🤝 친구")));
        mvc.perform(get("/users/" + c.getPublicId()).with(as(a))).andExpect(content().string(containsString("친구 요청")));
        mvc.perform(post("/me/profile/dm").param("policy", "ANYONE").with(as(a)).with(csrf())).andExpect(redirectedUrl("/me/profile"));
        assertThat(users.get(a.getId()).getDmPolicy()).isEqualTo(DmPolicy.ANYONE);
    }

    @Test
    void 차단하면_그_사람에게서_받은_개인_소식도_지워진다() {
        User a = user("가람"), b = user("나래"), c = user("다솜");
        friends.request(a.getId(), id(b));
        friends.request(c.getId(), id(b));
        assertThat(notifications.latest(b.getId())).hasSize(2);

        blocks.block(b.getId(), id(a));
        assertThat(notifications.latest(b.getId())).extracting(n -> n.text())
                .containsExactly("다솜님이 친구 요청을 보냈어요");
    }
}
