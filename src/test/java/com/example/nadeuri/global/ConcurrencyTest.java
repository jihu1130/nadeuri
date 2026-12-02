package com.example.nadeuri.global;

import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.friend.domain.FriendState;
import com.example.nadeuri.friend.service.FriendService;
import com.example.nadeuri.post.domain.Post;
import com.example.nadeuri.post.domain.PostCategory;
import com.example.nadeuri.post.domain.PostVisibility;
import com.example.nadeuri.post.dto.PostForm;
import com.example.nadeuri.post.service.PostService;
import com.example.nadeuri.report.domain.ReportReason;
import com.example.nadeuri.report.domain.ReportTarget;
import com.example.nadeuri.report.repository.ReportRepository;
import com.example.nadeuri.report.service.ReportService;
import com.example.nadeuri.user.domain.DmPolicy;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.dto.SignUpRequest;
import com.example.nadeuri.user.repository.UserBlockRepository;
import com.example.nadeuri.user.service.UserBlockService;
import com.example.nadeuri.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 같은 일을 동시에 여러 번 해도 한 번만 되고 오류가 나지 않는지.
 * "먼저 읽기 → 회원 행 잠그기 → 다시 확인"은 격리 수준이 READ COMMITTED일 때만 맞다 (application.yml의 transaction-isolation).
 * H2는 원래 READ COMMITTED라서, MySQL에서도 돌려 봐야 이 설정이 빠진 것을 알 수 있다.
 */
@SpringBootTest
@ActiveProfiles("h2")
class ConcurrencyTest {

    private static final int THREADS = 8;
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired FriendService friends;
    @Autowired DmService dm;
    @Autowired UserBlockService blocks;
    @Autowired UserBlockRepository blockRepository;
    @Autowired ReportService reports;
    @Autowired ReportRepository reportRepository;
    @Autowired PostService posts;
    @Autowired UserService users;

    private User user(String nickname) {
        String username = "z" + (System.nanoTime() % 1_000_000_000L) + SEQ.incrementAndGet();
        return users.signUp(new SignUpRequest(username, "abcd1234", "abcd1234", nickname));
    }

    private static UUID id(User u) {
        return UUID.fromString(u.getPublicId());
    }

    /** THREADS개를 동시에 시작해 결과나 예외를 모은다 */
    private static <T> List<Object> together(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> t : tasks) {
                futures.add(pool.submit(() -> {
                    go.await();
                    return t.call();
                }));
            }
            go.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<T> f : futures) {
                try {
                    results.add(f.get(30, TimeUnit.SECONDS));
                } catch (ExecutionException e) {
                    results.add(e.getCause());
                }
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static <T> List<Callable<T>> times(Callable<T> task) {
        List<Callable<T>> list = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) list.add(task);
        return list;
    }

    private static List<Object> failures(List<Object> results) {
        return results.stream().filter(r -> r instanceof Throwable).toList();
    }

    @Test
    void 서로_동시에_친구를_요청해도_한_쌍만_생기고_친구가_된다() throws Exception {
        for (int round = 0; round < 5; round++) {
            User a = user("가람"), b = user("나래");
            List<Callable<FriendState>> tasks = new ArrayList<>();
            for (int i = 0; i < THREADS / 2; i++) {
                tasks.add(() -> friends.request(a.getId(), id(b)));
                tasks.add(() -> friends.request(b.getId(), id(a)));
            }
            assertThat(failures(together(tasks))).isEmpty();
            assertThat(friends.state(a.getId(), b.getId())).isEqualTo(FriendState.FRIENDS);
            assertThat(friends.friends(a.getId())).hasSize(1);
        }
    }

    @Test
    void 동시에_차단해도_한_줄만_남는다() throws Exception {
        for (int round = 0; round < 5; round++) {
            User a = user("가람"), b = user("나래");
            assertThat(failures(together(times(() -> {
                blocks.block(a.getId(), id(b));
                return true;
            })))).isEmpty();
            assertThat(blockRepository.findBlockedIds(a.getId())).containsExactly(b.getId());
        }
    }

    @Test
    void 동시에_개인_채팅을_열어도_방이_하나다() throws Exception {
        for (int round = 0; round < 5; round++) {
            User a = user("가람"), b = user("나래");
            users.changeDmPolicy(a.getId(), DmPolicy.ANYONE);
            users.changeDmPolicy(b.getId(), DmPolicy.ANYONE);
            List<Callable<Long>> tasks = new ArrayList<>();
            for (int i = 0; i < THREADS / 2; i++) {
                tasks.add(() -> dm.openWith(a.getId(), id(b)).getId());
                tasks.add(() -> dm.openWith(b.getId(), id(a)).getId());
            }
            List<Object> results = together(tasks);
            assertThat(failures(results)).isEmpty();
            Set<Object> rooms = results.stream().collect(Collectors.toSet());
            assertThat(rooms).hasSize(1);
        }
    }

    @Test
    void 동시에_신고해도_한_건만_남는다() throws Exception {
        for (int round = 0; round < 5; round++) {
            User a = user("가람"), b = user("나래");
            List<Object> results = together(times(() -> {
                reports.report(a.getId(), ReportTarget.USER, b.getPublicId(), ReportReason.SPAM, null);
                return true;
            }));
            assertThat(failures(results)).allMatch(e -> e instanceof IllegalArgumentException);
            assertThat(reportRepository.findAll().stream().filter(r -> a.getId().equals(r.getReporterId()))).hasSize(1);
        }
    }

    @Test
    void 좋아요를_동시에_여러_번_눌러도_오류가_없고_한_줄을_넘지_않는다() throws Exception {
        User a = user("가람"), b = user("나래");
        Post p = posts.create(a.getId(), new PostForm(PostCategory.PLACE, PostVisibility.PUBLIC, "제목", "내용", null, "서울숲", null, null, null,
                List.of(), List.of()), null);
        UUID pid = UUID.fromString(p.getPublicId());
        for (int round = 0; round < 5; round++) {
            assertThat(failures(together(times(() -> posts.toggleLike(b.getId(), pid))))).isEmpty();
            assertThat(posts.detail(b.getId(), pid).likes()).as("짝수 번 눌렀으니 원래대로").isZero();
        }
    }
}
