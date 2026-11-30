package com.example.nadeuri.dm.service;

import com.example.nadeuri.dm.domain.DmMessage;
import com.example.nadeuri.dm.domain.DmRoom;
import com.example.nadeuri.dm.dto.DmChanged;
import com.example.nadeuri.dm.dto.DmMessageView;
import com.example.nadeuri.dm.dto.DmRoomView;
import com.example.nadeuri.dm.exception.DmRoomNotFoundException;
import com.example.nadeuri.dm.repository.DmMessageRepository;
import com.example.nadeuri.dm.repository.DmRoomRepository;
import com.example.nadeuri.friend.repository.FriendshipRepository;
import com.example.nadeuri.notification.dto.NotificationChanged;
import com.example.nadeuri.user.domain.DmPolicy;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.exception.UserNotFoundException;
import com.example.nadeuri.user.repository.UserBlockRepository;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 개인 채팅 (두 사람). 보낼 수 있는 때:
 * - 둘 중 누구도 차단하지 않았고
 * - 친구이거나, 받는 사람이 "누구나"로 설정했거나, 받는 사람이 이 방을 열어 둠(먼저 보냈거나 내 거래 글 문의)
 * 못 보내는 이유(차단·설정)는 구분해서 알려 주지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DmService {

    public static final int PAGE_SIZE = 50;
    private static final int LIST_MAX = 100;
    public static final String UNAVAILABLE = "지금은 이 회원에게 메시지를 보낼 수 없어요.";

    private final DmRoomRepository rooms;
    private final DmMessageRepository messages;
    private final FriendshipRepository friendships;
    private final UserRepository users;
    private final UserBlockRepository blocks;
    private final ApplicationEventPublisher events;

    public boolean canSend(Long from, Long to) {
        if (from.equals(to) || blocks.existsBetween(from, to)) return false;
        Long low = Math.min(from, to), high = Math.max(from, to);
        if (friendships.existsByUserLowAndUserHighAndAcceptedTrue(low, high)) return true;
        if (rooms.findByUserLowAndUserHigh(low, high).map(r -> r.isOpenFor(to)).orElse(false)) return true;
        return users.findById(to).map(u -> u.getDmPolicy() == DmPolicy.ANYONE).orElse(false);
    }

    /**
     * 그 회원과의 방 (없으면 만든다). 이미 있는 방은 지금 보낼 수 없어도 열어 볼 수 있다.
     * @throws IllegalArgumentException 새로 보낼 수 없음
     */
    @Transactional
    public DmRoom openWith(Long me, UUID publicId) {
        Long other = find(publicId);
        DmRoom existing = rooms.findByUserLowAndUserHigh(Math.min(me, other), Math.max(me, other)).orElse(null);
        if (existing != null) return existing;
        if (!canSend(me, other)) throw new IllegalArgumentException(UNAVAILABLE);
        return create(me, other);
    }

    /**
     * 거래 글 문의: 글쓴이가 "친구만"이어도 글을 올린 것으로 문의를 받겠다고 본다 (글쓰기 화면에서 안내).
     * @throws IllegalArgumentException 내 글이거나 차단한 사이
     */
    @Transactional
    public DmRoom openForTrade(Long me, Long sellerId) {
        if (me.equals(sellerId) || blocks.existsBetween(me, sellerId)) throw new IllegalArgumentException(UNAVAILABLE);
        DmRoom r = create(me, sellerId);
        open(r, sellerId);
        return r;
    }

    private DmRoom create(Long a, Long b) {
        Long low = Math.min(a, b), high = Math.max(a, b);
        users.lockById(low);   // 동시에 눌러도 방이 하나만 생기게
        return rooms.findByUserLowAndUserHigh(low, high).orElseGet(() -> rooms.saveAndFlush(new DmRoom(a, b)));
    }

    private void open(DmRoom r, Long userId) {
        if (r.getUserLow().equals(userId)) rooms.openLow(r.getId());
        else rooms.openHigh(r.getId());
    }

    /** 내 방이 아니면 404 */
    public DmRoom room(Long me, UUID roomId) {
        return rooms.findByPublicId(roomId.toString()).filter(r -> me != null && r.has(me))
                .orElseThrow(DmRoomNotFoundException::new);
    }

    public User otherUser(DmRoom r, Long me) {
        return users.findById(r.other(me)).orElseThrow(DmRoomNotFoundException::new);
    }

    public String publicIdOf(Long userId) {
        return users.findById(userId).map(User::getPublicId).orElse(null);
    }

    public List<DmRoomView> list(Long me) {
        return rooms.findMine(me, PageRequest.of(0, LIST_MAX)).stream().map(row -> {
            DmRoom r = (DmRoom) row[0];
            User u = (User) row[1];
            DmMessage m = (DmMessage) row[2];
            return new DmRoomView(r.getPublicId(), u.getNickname(), u.getTag(), u.getProfileImageUrl(),
                    m.isDeleted() ? "삭제된 메시지예요" : m.getContent(), m.getCreatedAt());
        }).toList();
    }

    /** 최근 메시지 (beforeId가 있으면 그 앞) 오래된 순 */
    public List<DmMessageView> history(Long me, UUID roomId, Long beforeId) {
        DmRoom r = room(me, roomId);
        List<DmMessage> list = new ArrayList<>(messages.findByRoomIdAndIdLessThanOrderByIdDesc(r.getId(),
                beforeId == null ? Long.MAX_VALUE : beforeId, PageRequest.of(0, PAGE_SIZE)));
        Collections.reverse(list);
        return views(r, list);
    }

    public List<DmMessageView> since(Long me, UUID roomId, long afterId) {
        DmRoom r = room(me, roomId);
        return views(r, messages.findByRoomIdAndIdGreaterThanOrderByIdAsc(r.getId(), afterId, PageRequest.of(0, PAGE_SIZE * 4)));
    }

    /**
     * 보내기. 보낸 사람은 이 방에서 답장을 받겠다고 본 것으로 친다.
     * @throws IllegalArgumentException 빈 글·너무 긴 글, 보낼 수 없는 사이
     */
    @Transactional
    public DmMessageView send(Long me, UUID roomId, String content) {
        DmRoom r = room(me, roomId);
        String text = content == null ? "" : content.strip();
        if (text.isEmpty()) throw new IllegalArgumentException("메시지를 입력해 주세요.");
        if (text.length() > DmMessage.MAX_LENGTH) {
            throw new IllegalArgumentException("메시지는 " + DmMessage.MAX_LENGTH + "자까지 보낼 수 있어요.");
        }
        Long other = r.other(me);
        if (!canSend(me, other)) throw new IllegalArgumentException(UNAVAILABLE);
        DmMessage m = messages.saveAndFlush(new DmMessage(r.getId(), me, text));
        rooms.touch(r.getId(), m.getId());
        if (!r.isOpenFor(me)) open(r, me);
        User sender = users.findById(me).orElseThrow(DmRoomNotFoundException::new);
        DmMessageView v = view(m, sender.getPublicId());
        events.publishEvent(new DmChanged(r.getPublicId(), me, other, "message", v, sender.getNickname()));
        return v;
    }

    /** @throws IllegalArgumentException 내 메시지가 아님 */
    @Transactional
    public void delete(Long me, UUID roomId, Long messageId) {
        DmRoom r = room(me, roomId);
        DmMessage m = messages.findById(messageId)
                .filter(x -> x.getRoomId().equals(r.getId()) && x.getSenderId().equals(me))
                .orElseThrow(() -> new IllegalArgumentException("내가 보낸 메시지만 지울 수 있어요."));
        m.delete();
        events.publishEvent(new DmChanged(r.getPublicId(), me, r.other(me), "deleted", view(m, publicIdOf(me)), null));
    }

    /** 읽음: 뒤로 가지 않고, 아직 오지 않은 메시지까지 읽을 수 없다 */
    @Transactional
    public void read(Long me, UUID roomId, long messageId) {
        DmRoom r = room(me, roomId);
        long id = Math.min(messageId, r.getLastMessageId());
        int changed = r.getUserLow().equals(me) ? rooms.readLow(r.getId(), id) : rooms.readHigh(r.getId(), id);
        if (changed > 0) events.publishEvent(new NotificationChanged(me, null));
    }

    /** 신고하려는 메시지 (그 방 사람만, 지운 메시지 제외) */
    public DmMessage readable(Long me, Long messageId) {
        return messages.findById(messageId).filter(m -> !m.isDeleted())
                .filter(m -> rooms.findById(m.getRoomId()).filter(r -> r.has(me)).isPresent())
                .orElseThrow(() -> new IllegalArgumentException("메시지를 찾을 수 없어요."));
    }

    /** 신고 처리: 메시지 지우기. 이미 지웠으면 false */
    @Transactional
    public boolean removeByAdmin(Long messageId) {
        DmMessage m = messages.findById(messageId).filter(x -> !x.isDeleted()).orElse(null);
        DmRoom r = m == null ? null : rooms.findById(m.getRoomId()).orElse(null);
        if (r == null) return false;
        m.delete();
        events.publishEvent(new DmChanged(r.getPublicId(), m.getSenderId(), r.other(m.getSenderId()), "deleted",
                view(m, publicIdOf(m.getSenderId())), null));
        return true;
    }

    /** 회원 탈퇴: 그 회원의 개인 채팅을 모두 지운다 */
    @Transactional
    public void removeAllFor(Long userId) {
        messages.deleteAllOf(userId);
        rooms.deleteAllOf(userId);
    }

    private List<DmMessageView> views(DmRoom r, List<DmMessage> list) {
        String low = publicIdOf(r.getUserLow()), high = publicIdOf(r.getUserHigh());
        return list.stream().map(m -> view(m, m.getSenderId().equals(r.getUserLow()) ? low : high)).toList();
    }

    private static DmMessageView view(DmMessage m, String senderPublicId) {
        return new DmMessageView(m.getId(), senderPublicId, m.getContent(), m.getCreatedAt(), m.isDeleted());
    }

    private Long find(UUID publicId) {
        return users.findByPublicId(publicId.toString()).orElseThrow(() -> new UserNotFoundException(publicId)).getId();
    }
}
