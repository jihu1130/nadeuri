package com.example.nadeuri.post.service;

import com.example.nadeuri.dm.domain.DmRoom;
import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.friend.repository.FriendshipRepository;
import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.gathering.repository.GatheringRepository;
import com.example.nadeuri.gathering.repository.ParticipantRepository;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.notification.domain.NotificationType;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.post.domain.*;
import com.example.nadeuri.post.dto.*;
import com.example.nadeuri.post.exception.PostNotFoundException;
import com.example.nadeuri.post.repository.*;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.exception.UserNotFoundException;
import com.example.nadeuri.user.repository.UserBlockRepository;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 이야기(블로그): 공간 소개, 공간 후기, 중고거래.
 * - 후기는 내가 참여했고 이미 시작한 모임만 연결할 수 있다. 함께한 사람 태그도 그 모임 참여자만
 * - 태그하면 그 사람에게 알리고, 그 사람은 스스로 뺄 수 있다 (뺀 뒤에는 다시 태그할 수 없다)
 * - 볼 수 없는 글은 없는 글과 똑같이 404. 내가 차단한 사람의 글과 댓글은 보이지 않는다
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PostService {

    public static final int PAGE_SIZE = 10;
    /** 하루에 쓸 수 있는 글 수 (도배 방지) */
    public static final int MAX_PER_DAY = 20;
    public static final int MAX_TAGS = 10;
    /** 연결할 모임 목록에 보여 주는 수 (최근 것부터) */
    private static final int GATHERING_CHOICES = 50;

    private final PostRepository posts;
    private final PostPhotoRepository photos;
    private final PostLikeRepository likes;
    private final PostCommentRepository comments;
    private final PostTagRepository tags;
    private final PostImageStorage storage;
    private final UserRepository users;
    private final UserBlockRepository blocks;
    private final FriendshipRepository friendships;
    private final GatheringRepository gatherings;
    private final ParticipantRepository participants;
    private final NotificationService notifications;
    private final DmService dm;

    // ----- 읽기 -----

    /** @param author 이 회원의 글만 (공개 UUID), null이면 모두 */
    public PostPage search(Long me, PostCategory category, UUID author, String q, int page) {
        long authorId = author == null ? 0 : users.findByPublicId(author.toString())
                .orElseThrow(() -> new UserNotFoundException(author)).getId();
        String word = q == null ? "" : q.strip().toLowerCase(Locale.ROOT);
        String like = "%" + word.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        int p = Math.max(0, Math.min(page, 1000));
        Set<PostCategory> categories = category == null ? EnumSet.allOf(PostCategory.class) : EnumSet.of(category);
        List<PostRow> rows = posts.search(me == null ? -1 : me, categories, authorId, like,
                        PageRequest.of(p, PAGE_SIZE)).stream()
                .map(r -> new PostRow((Post) r[0], (User) r[1], (Long) r[2], (Long) r[3], (String) r[4])).toList();
        // 꽉 찬 쪽이면 다음 쪽에 한 줄이라도 있는지 본다
        boolean more = rows.size() == PAGE_SIZE && !posts.search(me == null ? -1 : me, categories, authorId, like,
                PageRequest.of((p + 1) * PAGE_SIZE, 1)).isEmpty();
        return new PostPage(rows, p, more);
    }

    public PostDetail detail(Long me, UUID publicId) {
        Post p = visible(me, publicId);
        User author = users.findById(p.getAuthorId()).orElseThrow(PostNotFoundException::new);
        boolean mine = p.getAuthorId().equals(me);
        List<User> tagged = tags.findTagged(p.getId());
        return new PostDetail(p, author,
                p.getGatheringId() == null ? null : gatherings.findById(p.getGatheringId()).orElse(null),
                photos.findByPostIdOrderByPositionAscIdAsc(p.getId()), tagged,
                comments.findViews(p.getId(), me == null ? -1 : me),
                likes.countByPostId(p.getId()), me != null && likes.existsById(new PostLike.Key(p.getId(), me)),
                mine, me != null && tagged.stream().anyMatch(u -> u.getId().equals(me)),
                me != null && (mine || !blocks.existsBetween(me, p.getAuthorId())));
    }

    /** 볼 수 있는 글. 아니면 404 */
    public Post visible(Long me, UUID publicId) {
        Post p = posts.findByPublicId(publicId.toString()).orElseThrow(PostNotFoundException::new);
        if (!canView(p, me)) throw new PostNotFoundException();
        return p;
    }

    /** 이야기 사진을 볼 수 있는지. 사진이 붙은 글의 공개 범위를 그대로 따른다 */
    @Transactional(readOnly = true)
    public boolean canViewPhoto(Long me, String url) {
        return photos.findFirstByUrl(url)
                .flatMap(ph -> posts.findById(ph.getPostId()))
                .filter(p -> canView(p, me))
                .isPresent();
    }

    private boolean canView(Post p, Long me) {
        if (p.getAuthorId().equals(me)) return true;
        if (me != null && blocks.findBlockedIds(me).contains(p.getAuthorId())) return false;
        if (p.getVisibility() == PostVisibility.PUBLIC) return true;
        if (me == null || p.getVisibility() == PostVisibility.PRIVATE) return false;
        // 태그된 사람은 친구가 아니어도 볼 수 있어야 스스로 뺄 수 있다
        return friendships.existsByUserLowAndUserHighAndAcceptedTrue(Math.min(me, p.getAuthorId()), Math.max(me, p.getAuthorId()))
                || tags.findById(new PostTag.Key(p.getId(), me)).filter(t -> !t.isRemoved()).isPresent();
    }

    /** 글쓰기 화면의 태그 목록에서 나를 빼는 데 쓴다 */
    public String publicIdOf(Long me) {
        return dm.publicIdOf(me);
    }

    /** 글에 연결할 수 있는 모임: 내가 참여했고 이미 시작한 것, 최근 것부터 */
    public List<Gathering> gatheringChoices(Long me) {
        LocalDateTime now = Times.now();
        List<Gathering> all = new ArrayList<>(gatherings.findByMember(me, true));
        all.addAll(gatherings.findByMember(me, false));
        return all.stream().filter(g -> g.isStartedAt(now))
                .sorted(Comparator.comparing(Gathering::getStartAt).reversed()).limit(GATHERING_CHOICES).toList();
    }

    /** 고치기 화면에 채울 값 (글쓴이만) */
    public PostForm editForm(Long me, UUID publicId) {
        Post p = own(me, publicId);
        String gathering = p.getGatheringId() == null ? null
                : gatherings.findById(p.getGatheringId()).map(Gathering::getPublicId).orElse(null);
        return PostForm.of(p, gathering, tags.findTagged(p.getId()).stream().map(User::getPublicId).toList());
    }

    public List<PostPhoto> photosOf(Long me, UUID publicId) {
        return photos.findByPostIdOrderByPositionAscIdAsc(own(me, publicId).getId());
    }

    // ----- 쓰기 -----

    /** @throws IllegalArgumentException 값이 종류에 맞지 않음, 사진 문제, 하루 글 수 초과 */
    @Transactional
    public Post create(Long me, PostForm form, List<MultipartFile> files) {
        users.lockById(me);   // 동시에 여러 번 보내도 하루 글 수를 지킨다
        if (posts.countByAuthorIdAndCreatedAtAfter(me, Times.now().minusDays(1)) >= MAX_PER_DAY) {
            throw new IllegalArgumentException("글은 하루에 " + MAX_PER_DAY + "개까지 쓸 수 있어요.");
        }
        Post p = new Post(me, form.category());
        Gathering g = apply(p, me, form);
        posts.saveAndFlush(p);
        savePhotos(p, List.of(), files);
        saveTags(p, g, form);
        return p;
    }

    @Transactional
    public Post update(Long me, UUID publicId, PostForm form, List<MultipartFile> files) {
        Post p = own(me, publicId);
        Gathering g = apply(p, me, form);
        savePhotos(p, form.removePhotos() == null ? List.of() : form.removePhotos(), files);
        saveTags(p, g, form);
        return p;
    }

    /** 값 확인 후 글에 넣는다. 연결한 모임(없으면 null)을 돌려준다 */
    private Gathering apply(Post p, Long me, PostForm form) {
        String content = form.content().replace("\r\n", "\n").strip();
        if (content.length() > Post.CONTENT_MAX) {
            throw new IllegalArgumentException("내용은 5000자까지 쓸 수 있어요.");
        }
        Gathering g = null;
        if (p.getCategory() != PostCategory.TRADE && form.gathering() != null && !form.gathering().isBlank()) {
            g = gatherings.findByPublicId(form.gathering()).orElse(null);
            if (g == null || !participants.existsByGatheringIdAndUserId(g.getId(), me) || !g.isStartedAt(Times.now())) {
                throw new IllegalArgumentException("내가 참여했고 이미 시작한 모임만 고를 수 있어요.");
            }
        }
        String place = form.placeName() == null || form.placeName().isBlank() ? null : form.placeName().strip();
        // 고칠 때는 그사이 모임이 지워졌을 수 있으므로 장소만 있어도 된다
        if (p.getCategory() == PostCategory.REVIEW) {
            if (g == null && place == null) throw new IllegalArgumentException("후기를 남길 모임이나 장소를 골라 주세요.");
            if (form.rating() == null) throw new IllegalArgumentException("별점을 골라 주세요.");
        }
        if (p.getCategory() == PostCategory.PLACE && g == null && place == null) {
            throw new IllegalArgumentException("소개할 장소를 적거나 다녀온 모임을 골라 주세요.");
        }
        if (p.getCategory() == PostCategory.TRADE && form.price() == null) {
            throw new IllegalArgumentException("가격을 적어 주세요. 나눔이면 0을 적어 주세요.");
        }
        if (place == null && g != null) {
            place = g.getPlaceName().length() <= Post.PLACE_MAX ? g.getPlaceName() : g.getPlaceName().substring(0, Post.PLACE_MAX);
        }
        p.change(form.visibility(), form.title().strip(), content, g == null ? null : g.getId(), place,
                form.rating(), form.price(), form.tradeStatus());
        return g;
    }

    private void savePhotos(Post p, List<Long> remove, List<MultipartFile> files) {
        List<MultipartFile> added = files == null ? List.of() : files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        List<PostPhoto> current = photos.findByPostIdOrderByPositionAscIdAsc(p.getId());
        List<PostPhoto> kept = new ArrayList<>(current.stream().filter(x -> !remove.contains(x.getId())).toList());
        if (kept.size() + added.size() > Post.PHOTO_MAX) {
            throw new IllegalArgumentException("사진은 " + Post.PHOTO_MAX + "장까지 올릴 수 있어요.");
        }
        List<String> stored = new ArrayList<>();
        onRollback(() -> stored.forEach(storage::delete));   // 저장에 실패하면 올린 파일을 남기지 않는다
        for (MultipartFile f : added) stored.add(storage.store(f));
        List<PostPhoto> gone = current.stream().filter(x -> remove.contains(x.getId())).toList();
        photos.deleteAll(gone);
        onCommit(() -> gone.forEach(x -> storage.delete(x.getUrl())));
        for (int i = 0; i < kept.size(); i++) kept.get(i).moveTo(i);
        for (int i = 0; i < stored.size(); i++) photos.save(new PostPhoto(p.getId(), kept.size() + i, stored.get(i)));
    }

    /** 태그 맞추기. 모임이 없거나 나만 보기·거래 글이면 태그하지 않는다 */
    private void saveTags(Post p, Gathering g, PostForm form) {
        Set<Long> wanted = new LinkedHashSet<>();
        if (g != null && p.getVisibility() != PostVisibility.PRIVATE && form.tags() != null) {
            Set<Long> members = new HashSet<>(participants.findUserIdsByGatheringId(g.getId()));
            for (String publicId : form.tags()) {
                users.findByPublicId(publicId).map(User::getId)
                        .filter(id -> !id.equals(p.getAuthorId()) && members.contains(id))
                        .filter(id -> !blocks.existsBetween(id, p.getAuthorId()))
                        .ifPresent(wanted::add);
            }
        }
        if (wanted.size() > MAX_TAGS) {
            throw new IllegalArgumentException("함께한 사람은 " + MAX_TAGS + "명까지 태그할 수 있어요.");
        }
        Map<Long, PostTag> existing = new HashMap<>();
        for (PostTag t : tags.findByPostId(p.getId())) existing.put(t.getUserId(), t);
        existing.values().stream().filter(t -> !t.isRemoved() && !wanted.contains(t.getUserId())).forEach(tags::delete);
        for (Long userId : wanted) {
            if (existing.containsKey(userId)) continue;   // 이미 태그됐거나 스스로 뺀 사람
            tags.save(new PostTag(p.getId(), userId));
            notifications.personal(userId, NotificationType.TAGGED, p.getTitle(), p.getAuthorId(), null, p.link());
        }
    }

    @Transactional
    public void delete(Long me, UUID publicId) {
        deleteWithRecords(own(me, publicId));
    }

    private void deleteWithRecords(Post p) {
        List<PostPhoto> list = photos.findByPostIdOrderByPositionAscIdAsc(p.getId());
        onCommit(() -> list.forEach(x -> storage.delete(x.getUrl())));
        photos.deleteAll(list);
        likes.deleteByPost(p.getId());
        comments.deleteByPost(p.getId());
        tags.deleteByPost(p.getId());
        notifications.removeByLink(p.link());
        posts.deleteById(p.getId());
    }

    /** 거래 상태만 바꾸기 (글쓴이) */
    @Transactional
    public void changeTradeStatus(Long me, UUID publicId, TradeStatus status) {
        own(me, publicId).changeTradeStatus(status);
    }

    /** @return 좋아요가 된 상태면 true */
    @Transactional
    public boolean toggleLike(Long me, UUID publicId) {
        Post p = visible(me, publicId);
        users.lockById(me);   // 빨리 두 번 눌러도 한 줄만
        if (likes.deleteOne(p.getId(), me) > 0) return false;
        likes.save(new PostLike(p.getId(), me));
        return true;
    }

    /** @throws IllegalArgumentException 빈 글·너무 긴 글, 글쓴이와 차단 관계 */
    @Transactional
    public void comment(Long me, UUID publicId, String content) {
        Post p = visible(me, publicId);
        String text = content == null ? "" : content.replace("\r\n", "\n").strip();
        if (text.isEmpty()) throw new IllegalArgumentException("댓글을 입력해 주세요.");
        if (text.length() > PostComment.MAX_LENGTH) throw new IllegalArgumentException("댓글은 500자까지 쓸 수 있어요.");
        if (!p.getAuthorId().equals(me) && blocks.existsBetween(me, p.getAuthorId())) {
            throw new IllegalArgumentException("지금은 이 글에 댓글을 쓸 수 없어요.");
        }
        comments.save(new PostComment(p.getId(), me, text));
        notifications.personal(p.getAuthorId(), NotificationType.COMMENTED, p.getTitle(), me, text, p.link());
    }

    /** 댓글 지우기: 댓글 쓴 사람 또는 글쓴이 */
    @Transactional
    public void deleteComment(Long me, UUID publicId, Long commentId) {
        Post p = visible(me, publicId);
        PostComment c = comments.findById(commentId).filter(x -> x.getPostId().equals(p.getId()))
                .filter(x -> x.getUserId().equals(me) || p.getAuthorId().equals(me))
                .orElseThrow(PostNotFoundException::new);
        comments.delete(c);
    }

    /** 태그된 내가 스스로 빼기 */
    @Transactional
    public void untagMe(Long me, UUID publicId) {
        Post p = visible(me, publicId);
        tags.findById(new PostTag.Key(p.getId(), me)).ifPresent(PostTag::remove);
    }

    /**
     * 거래 글 문의: 판매자와의 개인 채팅방을 연다.
     * @throws IllegalArgumentException 거래가 끝났거나 내 글, 차단 관계
     */
    @Transactional
    public DmRoom inquire(Long me, UUID publicId) {
        Post p = visible(me, publicId);
        if (!p.isTrade() || p.isSold()) throw new IllegalArgumentException("문의할 수 없는 글이에요.");
        return dm.openForTrade(me, p.getAuthorId());
    }

    /** 볼 수 있는 글의 댓글. 아니면 404 */
    public PostComment visibleComment(Long me, Long commentId) {
        PostComment c = comments.findById(commentId).orElseThrow(PostNotFoundException::new);
        posts.findById(c.getPostId()).filter(p -> canView(p, me)).orElseThrow(PostNotFoundException::new);
        return c;
    }

    public String linkOf(PostComment c) {
        return posts.findById(c.getPostId()).map(p -> p.link() + "#comments").orElse(null);
    }

    /** 신고 처리: 글 지우기. 이미 없으면 false */
    @Transactional
    public boolean removeByAdmin(Long postId) {
        Post p = posts.findById(postId).orElse(null);
        if (p == null) return false;
        deleteWithRecords(p);
        return true;
    }

    /** 신고 처리: 댓글 지우기. 이미 없으면 false */
    @Transactional
    public boolean removeCommentByAdmin(Long commentId) {
        PostComment c = comments.findById(commentId).orElse(null);
        if (c == null) return false;
        comments.delete(c);
        return true;
    }

    /** 회원 탈퇴: 쓴 글·댓글·좋아요·태그 */
    @Transactional
    public void removeAllFor(Long userId) {
        posts.findByAuthorId(userId).forEach(this::deleteWithRecords);
        comments.deleteAllOf(userId);
        likes.deleteAllOf(userId);
        tags.deleteAllOf(userId);
    }

    /** 글쓴이가 아니면 404 */
    private Post own(Long me, UUID publicId) {
        return posts.findByPublicId(publicId.toString()).filter(p -> p.getAuthorId().equals(me))
                .orElseThrow(PostNotFoundException::new);
    }

    private static void onCommit(Runnable task) {
        after(TransactionSynchronization.STATUS_COMMITTED, task);
    }

    private static void onRollback(Runnable task) {
        after(TransactionSynchronization.STATUS_ROLLED_BACK, task);
    }

    private static void after(int wanted, Runnable task) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == wanted) task.run();
            }
        });
    }
}
