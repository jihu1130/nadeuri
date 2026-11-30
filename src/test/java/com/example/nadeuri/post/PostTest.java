package com.example.nadeuri.post;

import com.example.nadeuri.dm.domain.DmRoom;
import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.friend.service.FriendService;
import com.example.nadeuri.gathering.domain.ActivityTag;
import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.gathering.domain.Participant;
import com.example.nadeuri.gathering.repository.GatheringRepository;
import com.example.nadeuri.gathering.repository.ParticipantRepository;
import com.example.nadeuri.gathering.service.GatheringService;
import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.post.domain.*;
import com.example.nadeuri.post.dto.PostForm;
import com.example.nadeuri.post.dto.PostRow;
import com.example.nadeuri.post.exception.PostNotFoundException;
import com.example.nadeuri.post.service.PostImageStorage;
import com.example.nadeuri.post.service.PostService;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.dto.SignUpRequest;
import com.example.nadeuri.user.service.UserBlockService;
import com.example.nadeuri.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 이야기(블로그): 글 종류, 공개 범위, 태그, 거래, 좋아요·댓글, 사진, 검색 */
@SpringBootTest(properties = "nadeuri.upload-dir=${java.io.tmpdir}/nadeuri-post-test")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PostTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired PostService posts;
    @Autowired PostImageStorage storage;
    @Autowired UserService users;
    @Autowired FriendService friends;
    @Autowired UserBlockService blocks;
    @Autowired DmService dm;
    @Autowired NotificationService notifications;
    @Autowired GatheringService gatheringService;
    @Autowired GatheringRepository gatherings;
    @Autowired ParticipantRepository participants;

    private User user(String nickname) {
        String username = "p" + (System.nanoTime() % 1_000_000_000L) + SEQ.incrementAndGet();
        return users.signUp(new SignUpRequest(username, "abcd1234", "abcd1234", nickname));
    }

    private Gathering gathering(boolean started, User host, User... members) {
        var start = started ? Times.now().minusHours(3) : Times.now().plusDays(1);
        Gathering g = gatherings.save(new Gathering("한강 러닝", null, ActivityTag.WALK, "여의도 한강공원", 37.5, 127.0,
                start, start.plusHours(2), 10));
        participants.save(new Participant(g.getId(), host.getId(), true));
        for (User m : members) participants.save(new Participant(g.getId(), m.getId(), false));
        return g;
    }

    private static UUID id(User u) {
        return UUID.fromString(u.getPublicId());
    }

    private static UUID id(Post p) {
        return UUID.fromString(p.getPublicId());
    }

    private static RequestPostProcessor as(User u) {
        return oauth2Login().oauth2User(new LoginUser(u.getId(), u.getNickname(), null));
    }

    private static PostForm place(String title, PostVisibility v) {
        return new PostForm(PostCategory.PLACE, v, title, "내용", null, "서울숲", null, null, null, List.of(), List.of());
    }

    private static PostForm review(String title, Gathering g, PostVisibility v, User... tags) {
        return new PostForm(PostCategory.REVIEW, v, title, "좋았어요", g == null ? null : g.getPublicId(), null, 4, null, null,
                java.util.Arrays.stream(tags).map(User::getPublicId).toList(), List.of());
    }

    private static PostForm trade(String title, Integer price) {
        return new PostForm(PostCategory.TRADE, PostVisibility.PUBLIC, title, "한 번 신었어요", null, "합정역", 5, price, null, List.of(), List.of());
    }

    private static MultipartFile photo(int w, int h) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), "png", o);
        return new MockMultipartFile("photos", "a.png", "image/png", o.toByteArray());
    }

    private Path file(String url) {
        return storage.directory().resolve(url.substring(PostImageStorage.URL_PREFIX.length()));
    }

    private List<String> titles(User me, PostCategory c, UUID author, String q) {
        return posts.search(me == null ? null : me.getId(), c, author, q, 0).rows().stream().map(r -> r.post().getTitle()).toList();
    }

    @Test
    void 공개_범위와_차단에_따라_보인다() {
        User a = user("글쓴이"), friend = user("친구"), other = user("남");
        friends.request(a.getId(), id(friend));
        friends.accept(friend.getId(), id(a));
        Post pub = posts.create(a.getId(), place("공개", PostVisibility.PUBLIC), null);
        Post fr = posts.create(a.getId(), place("친구글", PostVisibility.FRIENDS), null);
        Post pr = posts.create(a.getId(), place("비밀", PostVisibility.PRIVATE), null);

        assertThat(titles(a, null, id(a), "")).containsExactly("비밀", "친구글", "공개");
        assertThat(titles(friend, null, id(a), "")).containsExactly("친구글", "공개");
        assertThat(titles(other, null, id(a), "")).containsExactly("공개");
        assertThat(titles(null, null, id(a), "")).containsExactly("공개");
        assertThat(posts.detail(friend.getId(), id(fr)).post().getTitle()).isEqualTo("친구글");
        assertThatThrownBy(() -> posts.detail(other.getId(), id(fr))).isInstanceOf(PostNotFoundException.class);
        assertThatThrownBy(() -> posts.detail(null, id(fr))).isInstanceOf(PostNotFoundException.class);
        assertThatThrownBy(() -> posts.detail(friend.getId(), id(pr))).isInstanceOf(PostNotFoundException.class);
        assertThatThrownBy(() -> posts.toggleLike(other.getId(), id(pr))).isInstanceOf(PostNotFoundException.class);

        blocks.block(other.getId(), id(a));
        assertThat(titles(other, null, id(a), "")).isEmpty();
        assertThatThrownBy(() -> posts.detail(other.getId(), id(pub))).isInstanceOf(PostNotFoundException.class);
        assertThat(posts.detail(a.getId(), id(pub)).post()).isNotNull();
    }

    @Test
    void 종류마다_필요한_값을_확인하고_맞지_않는_값은_버린다() {
        User a = user("글쓴이"), b = user("참여자"), out = user("남");
        Gathering done = gathering(true, a, b), future = gathering(false, a, b);
        assertThatThrownBy(() -> posts.create(a.getId(), review("후기", future, PostVisibility.PUBLIC), null)).hasMessageContaining("이미 시작한");
        assertThatThrownBy(() -> posts.create(out.getId(), review("후기", done, PostVisibility.PUBLIC), null)).hasMessageContaining("내가 참여했고");
        assertThatThrownBy(() -> posts.create(a.getId(), review("후기", null, PostVisibility.PUBLIC), null)).hasMessageContaining("모임이나 장소");
        assertThatThrownBy(() -> posts.create(a.getId(), trade("러닝화", null), null)).hasMessageContaining("가격");
        Post r = posts.create(a.getId(), review("후기", done, PostVisibility.PUBLIC), null);
        assertThat(r.getPlaceName()).as("장소를 비우면 모임 장소").isEqualTo("여의도 한강공원");
        assertThat(r.stars()).isEqualTo("★★★★☆");
        Post t = posts.create(a.getId(), trade("러닝화", 0), null);
        assertThat(t.getRating()).isNull();
        assertThat(t.getTradeStatus()).isEqualTo(TradeStatus.SELLING);
        assertThat(t.priceLabel()).isEqualTo("나눔");
        assertThat(posts.gatheringChoices(a.getId())).extracting(Gathering::getId).containsExactly(done.getId());
    }

    @Test
    void 같은_모임_참여자만_태그되고_알림이_가며_스스로_빼면_다시_태그할_수_없다() {
        User a = user("글쓴이"), b = user("함께"), out = user("남");
        Gathering g = gathering(true, a, b);
        Post p = posts.create(a.getId(), review("후기", g, PostVisibility.FRIENDS, b, out, a), null);
        assertThat(posts.detail(a.getId(), id(p)).tagged()).extracting(User::getId).containsExactly(b.getId());
        assertThat(notifications.latest(b.getId()).get(0).text()).isEqualTo("글쓴이님이 이야기에 나를 태그했어요");
        assertThat(notifications.latest(b.getId()).get(0).url()).isEqualTo("/posts/" + p.getPublicId());
        assertThat(posts.detail(b.getId(), id(p)).taggedMe()).as("친구가 아니어도 태그된 글은 볼 수 있음").isTrue();

        posts.untagMe(b.getId(), id(p));
        assertThat(posts.detail(a.getId(), id(p)).tagged()).isEmpty();
        assertThatThrownBy(() -> posts.detail(b.getId(), id(p))).isInstanceOf(PostNotFoundException.class);
        posts.update(a.getId(), id(p), review("후기2", g, PostVisibility.FRIENDS, b), null);
        assertThat(posts.detail(a.getId(), id(p)).tagged()).isEmpty();
        assertThat(notifications.latest(b.getId())).hasSize(1);

        Post secret = posts.create(a.getId(), review("비밀", g, PostVisibility.PRIVATE, b), null);
        assertThat(posts.detail(a.getId(), id(secret)).tagged()).isEmpty();
    }

    @Test
    void 거래_글은_친구가_아니어도_문의할_수_있고_끝나면_못한다() {
        User seller = user("판매자"), buyer = user("구매자");
        Post p = posts.create(seller.getId(), trade("러닝화", 30000), null);
        assertThat(p.priceLabel()).isEqualTo("30,000원");
        assertThat(dm.canSend(buyer.getId(), seller.getId())).isFalse();
        DmRoom r = posts.inquire(buyer.getId(), id(p));
        dm.send(buyer.getId(), UUID.fromString(r.getPublicId()), "아직 있나요?");
        dm.send(seller.getId(), UUID.fromString(r.getPublicId()), "네");
        assertThatThrownBy(() -> posts.inquire(seller.getId(), id(p))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> posts.changeTradeStatus(buyer.getId(), id(p), TradeStatus.SOLD)).isInstanceOf(PostNotFoundException.class);
        posts.changeTradeStatus(seller.getId(), id(p), TradeStatus.SOLD);
        assertThatThrownBy(() -> posts.inquire(user("늦은사람").getId(), id(p))).hasMessageContaining("문의할 수 없는");
        User bad = user("차단당함");
        Post q = posts.create(seller.getId(), trade("양말", 1000), null);
        blocks.block(seller.getId(), id(bad));
        assertThatThrownBy(() -> posts.inquire(bad.getId(), id(q))).hasMessage(DmService.UNAVAILABLE);
    }

    @Test
    void 좋아요와_댓글() {
        User a = user("글쓴이"), b = user("손님"), c = user("남");
        Post p = posts.create(a.getId(), place("장소", PostVisibility.PUBLIC), null);
        assertThat(posts.toggleLike(b.getId(), id(p))).isTrue();
        assertThat(posts.detail(b.getId(), id(p)).likes()).isEqualTo(1);
        assertThat(posts.toggleLike(b.getId(), id(p))).isFalse();

        posts.comment(b.getId(), id(p), " 저도 가 봤어요 ");
        posts.comment(c.getId(), id(p), "좋네요");
        assertThat(notifications.latest(a.getId())).extracting(n -> n.detail()).contains("저도 가 봤어요", "좋네요");
        assertThatThrownBy(() -> posts.comment(b.getId(), id(p), "  ")).isInstanceOf(IllegalArgumentException.class);
        var list = posts.detail(a.getId(), id(p)).comments();
        assertThat(list).extracting(x -> x.content()).containsExactly("저도 가 봤어요", "좋네요");
        assertThatThrownBy(() -> posts.deleteComment(b.getId(), id(p), list.get(1).id())).isInstanceOf(PostNotFoundException.class);
        posts.deleteComment(a.getId(), id(p), list.get(1).id());
        posts.deleteComment(b.getId(), id(p), list.get(0).id());
        assertThat(posts.detail(a.getId(), id(p)).comments()).isEmpty();

        blocks.block(a.getId(), id(b));
        assertThatThrownBy(() -> posts.comment(b.getId(), id(p), "왜요")).hasMessageContaining("쓸 수 없어요");
    }

    @Test
    void 사진은_다섯_장까지_줄여서_저장하고_지우면_파일도_지운다() throws Exception {
        User a = user("글쓴이");
        Post p = posts.create(a.getId(), place("사진", PostVisibility.PUBLIC), List.of(photo(3000, 1000), photo(20, 20)));
        var saved = posts.photosOf(a.getId(), id(p));
        assertThat(saved).hasSize(2);
        BufferedImage img = ImageIO.read(file(saved.get(0).getUrl()).toFile());
        assertThat(img.getWidth()).isEqualTo(1600);
        assertThat(titles(a, null, id(a), "")).containsExactly("사진");
        PostRow row = posts.search(a.getId(), null, id(a), "", 0).rows().get(0);
        assertThat(row.photo()).isEqualTo(saved.get(0).getUrl());

        List<MultipartFile> four = List.of(photo(5, 5), photo(5, 5), photo(5, 5), photo(5, 5));
        assertThatThrownBy(() -> posts.update(a.getId(), id(p), place("사진", PostVisibility.PUBLIC), four)).hasMessageContaining("5장까지");
        PostForm removeFirst = new PostForm(PostCategory.PLACE, PostVisibility.PUBLIC, "사진", "내용", null, "서울숲", null, null, null,
                List.of(), List.of(saved.get(0).getId()));
        posts.update(a.getId(), id(p), removeFirst, four);
        assertThat(posts.photosOf(a.getId(), id(p))).extracting(PostPhoto::getPosition).containsExactly(0, 1, 2, 3, 4);
        assertThat(Files.exists(file(saved.get(0).getUrl()))).isFalse();

        long before;
        try (var s = Files.list(storage.directory())) { before = s.count(); }
        MultipartFile bad = new MockMultipartFile("photos", "a.jpg", "image/jpeg", "<script>".getBytes());
        assertThatThrownBy(() -> posts.create(a.getId(), place("나쁜", PostVisibility.PUBLIC), List.of(photo(5, 5), bad)))
                .hasMessageContaining("사진만");
        try (var s = Files.list(storage.directory())) { assertThat(s.count()).as("실패하면 파일도 남지 않음").isEqualTo(before); }

        var last = posts.photosOf(a.getId(), id(p));
        posts.delete(a.getId(), id(p));
        assertThat(last).allSatisfy(x -> assertThat(Files.exists(file(x.getUrl()))).isFalse());
        assertThatThrownBy(() -> posts.detail(a.getId(), id(p))).isInstanceOf(PostNotFoundException.class);
    }

    @Test
    void 종류와_낱말로_찾고_특수문자는_글자_그대로_본다() {
        User a = user("글쓴이");
        posts.create(a.getId(), trade("RUNNING 100% 정품", 100), null);
        posts.create(a.getId(), place("공원 산책", PostVisibility.PUBLIC), null);
        assertThat(titles(a, PostCategory.TRADE, id(a), "")).containsExactly("RUNNING 100% 정품");
        assertThat(titles(a, null, id(a), "running")).containsExactly("RUNNING 100% 정품");
        assertThat(titles(a, null, id(a), "서울숲")).as("장소로도").containsExactly("공원 산책");
        assertThat(titles(a, null, id(a), "100%")).hasSize(1);
        assertThat(titles(a, null, id(a), "%")).hasSize(1);
        assertThat(titles(a, null, id(a), "_")).isEmpty();
        assertThat(titles(a, null, id(a), "!")).isEmpty();
    }

    @Test
    void 쪽을_나누고_하루_글_수를_지킨다() {
        User a = user("글쓴이");
        for (int i = 0; i < PostService.MAX_PER_DAY; i++) posts.create(a.getId(), place("글" + i, PostVisibility.PUBLIC), null);
        assertThatThrownBy(() -> posts.create(a.getId(), place("더", PostVisibility.PUBLIC), null)).hasMessageContaining("하루에");
        var first = posts.search(a.getId(), null, id(a), "", 0);
        assertThat(first.rows()).hasSize(PostService.PAGE_SIZE);
        assertThat(first.hasNext()).isTrue();
        var second = posts.search(a.getId(), null, id(a), "", 1);
        assertThat(second.rows()).hasSize(PostService.MAX_PER_DAY - PostService.PAGE_SIZE);
        assertThat(second.hasNext()).isFalse();
    }

    @Test
    void 모임을_지우면_글은_남고_탈퇴하면_글과_기록이_사라진다() throws Exception {
        User a = user("글쓴이"), b = user("참여자");
        Gathering g = gathering(true, a, b);
        Post p = posts.create(b.getId(), review("후기", g, PostVisibility.PUBLIC, a), List.of(photo(5, 5)));
        posts.comment(a.getId(), id(p), "댓글");
        posts.toggleLike(a.getId(), id(p));
        gatheringService.delete(g.getId(), a.getId());
        assertThat(posts.detail(a.getId(), id(p)).gathering()).isNull();
        assertThat(posts.detail(a.getId(), id(p)).post().getPlaceName()).isEqualTo("여의도 한강공원");
        users.withdraw(a.getId(), "abcd1234");
        var d = posts.detail(b.getId(), id(p));
        assertThat(d.comments()).isEmpty();
        assertThat(d.likes()).isZero();
        assertThat(d.tagged()).isEmpty();
        String url = d.photos().get(0).getUrl();
        users.withdraw(b.getId(), "abcd1234");
        assertThatThrownBy(() -> posts.detail(null, id(p))).isInstanceOf(PostNotFoundException.class);
        assertThat(Files.exists(file(url))).isFalse();
    }

    @Test
    void 화면과_권한() throws Exception {
        User a = user("글쓴이"), b = user("손님");
        mvc.perform(get("/posts")).andExpect(status().isOk()).andExpect(content().string(containsString("나들이 이야기")));
        mvc.perform(get("/posts/new")).andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(get("/posts/new").with(as(a))).andExpect(status().isOk());
        mvc.perform(multipart("/posts").param("category", "PLACE").param("visibility", "PUBLIC").param("title", "x").param("content", "y")
                .with(as(a))).andExpect(status().isForbidden());   // CSRF
        mvc.perform(multipart("/posts").param("category", "PLACE").param("visibility", "PUBLIC").param("title", "").param("content", "y")
                .with(as(a)).with(csrf())).andExpect(status().isOk()).andExpect(content().string(containsString("제목을 적어 주세요.")));
        mvc.perform(multipart("/posts").file((MockMultipartFile) photo(8, 8)).param("category", "PLACE").param("visibility", "PUBLIC")
                        .param("title", "<b>제목</b>").param("content", "내용<script>alert(1)</script>").param("placeName", "서울숲").param("rating", "").param("price", "")
                        .with(as(a)).with(csrf()))
                .andExpect(redirectedUrlPattern("/posts/*"));
        Post p = posts.search(a.getId(), null, id(a), "", 0).rows().get(0).post();
        String url = "/posts/" + p.getPublicId();
        mvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;script&gt;")))
                .andExpect(content().string(not(containsString("<script>alert"))))
                .andExpect(content().string(containsString("map.kakao.com/link/search/")));
        mvc.perform(get(posts.photosOf(a.getId(), id(p)).get(0).getUrl())).andExpect(status().isOk());
        mvc.perform(get(url + "/edit").with(as(b))).andExpect(status().isNotFound());
        mvc.perform(get(url + "/edit").with(as(a))).andExpect(status().isOk());
        mvc.perform(post(url + "/delete").with(as(b)).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post(url + "/like").with(csrf())).andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(post(url + "/like").with(as(b)).with(csrf())).andExpect(redirectedUrl(url + "#like"));
        mvc.perform(post(url + "/comments").param("content", "안녕").with(as(b)).with(csrf())).andExpect(redirectedUrl(url + "#comments"));
        mvc.perform(get("/posts").param("category", "NOPE")).andExpect(status().isBadRequest());
        mvc.perform(get("/posts").param("q", "제목").param("page", "-5")).andExpect(status().isOk());
        Post t = posts.create(a.getId(), trade("신발", 1000), null);
        mvc.perform(get(t.link()).with(as(a))).andExpect(status().isOk()).andExpect(content().string(containsString("예약 중")));
        mvc.perform(get(t.link()).with(as(b))).andExpect(content().string(containsString("판매자에게 문의")));
        mvc.perform(post(t.link() + "/inquire").with(as(b)).with(csrf())).andExpect(redirectedUrlPattern("/messages/*"));
    }
}
