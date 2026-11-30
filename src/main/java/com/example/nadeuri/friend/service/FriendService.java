package com.example.nadeuri.friend.service;

import com.example.nadeuri.dm.repository.DmRoomRepository;
import com.example.nadeuri.friend.domain.FriendState;
import com.example.nadeuri.friend.domain.Friendship;
import com.example.nadeuri.friend.repository.FriendshipRepository;
import com.example.nadeuri.notification.domain.NotificationType;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.exception.UserNotFoundException;
import com.example.nadeuri.user.repository.UserBlockRepository;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 친구: 요청 → 수락. 한쪽이 끊으면 양쪽에서 빠진다.
 * 둘 중 한쪽이 차단했으면 요청할 수 없다 (차단한 줄 알 수 없게 안내는 같은 문구).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FriendService {

    /** 답을 기다리는 요청은 한 사람이 이만큼까지 (마구 보내지 못하게) */
    public static final int MAX_PENDING = 50;
    public static final String UNAVAILABLE = "지금은 이 회원에게 친구 요청을 보낼 수 없어요.";
    private static final Pattern HANDLE = Pattern.compile("^@?(.+)#([0-9]{4})$");

    private final FriendshipRepository friendships;
    private final UserRepository users;
    private final UserBlockRepository blocks;
    private final DmRoomRepository dmRooms;
    private final NotificationService notifications;

    public FriendState state(Long me, Long other) {
        return friendships.findByUserLowAndUserHigh(Math.min(me, other), Math.max(me, other))
                .map(f -> f.isAccepted() ? FriendState.FRIENDS
                        : f.getRequesterId().equals(me) ? FriendState.SENT : FriendState.RECEIVED)
                .orElse(FriendState.NONE);
    }

    public List<User> friends(Long me) {
        return friendships.findFriends(me);
    }

    public List<User> received(Long me) {
        return friendships.findReceived(me);
    }

    public List<User> sent(Long me) {
        return friendships.findSent(me);
    }

    /**
     * 친구 요청. 상대가 먼저 보낸 요청이 있으면 바로 친구가 된다.
     * @return 지금 상태 (SENT 또는 FRIENDS)
     * @throws IllegalArgumentException 나 자신, 차단, 요청이 너무 많음
     */
    @Transactional
    public FriendState request(Long me, UUID publicId) {
        User target = find(publicId);
        Long other = target.getId();
        if (other.equals(me)) {
            throw new IllegalArgumentException("나에게는 친구 요청을 보낼 수 없어요.");
        }
        if (blocks.existsBetween(me, other)) {
            throw new IllegalArgumentException(UNAVAILABLE);
        }
        Long low = Math.min(me, other), high = Math.max(me, other);
        users.lockById(low);   // 두 사람이 동시에 요청해도 한 줄만 생기게 한 줄로 세운다
        Friendship f = friendships.findByUserLowAndUserHigh(low, high).orElse(null);
        if (f == null) {
            if (friendships.countSent(me) >= MAX_PENDING) {
                throw new IllegalArgumentException("답을 기다리는 친구 요청이 너무 많아요. 보낸 요청을 정리해 주세요.");
            }
            friendships.save(new Friendship(me, other));
            notifications.personal(other, NotificationType.FRIEND_REQUESTED, "친구", me, null, "/friends");
            return FriendState.SENT;
        }
        if (!f.isAccepted() && !f.getRequesterId().equals(me)) {
            accept(f, me);
        }
        return state(me, other);
    }

    /** "닉네임#1234"로 요청 */
    @Transactional
    public FriendState requestByHandle(Long me, String handle) {
        Matcher m = HANDLE.matcher(handle == null ? "" : handle.strip());
        if (!m.matches()) {
            throw new IllegalArgumentException("닉네임#번호 4자리로 적어 주세요. 예) 하늘#0427");
        }
        List<User> found = users.findTop200ByNickname(m.group(1)).stream()
                .filter(u -> u.getNickname().equals(m.group(1)) && u.getTag().equals(m.group(2))).toList();
        if (found.isEmpty()) {
            throw new IllegalArgumentException("그 닉네임과 번호의 회원을 찾지 못했어요.");
        }
        if (found.size() > 1) {
            throw new IllegalArgumentException("닉네임과 번호가 같은 회원이 여러 명이에요. 그 사람의 프로필에서 요청해 주세요.");
        }
        return request(me, UUID.fromString(found.get(0).getPublicId()));
    }

    /** @throws IllegalArgumentException 받은 요청이 없음 (그새 취소됨 등) */
    @Transactional
    public void accept(Long me, UUID publicId) {
        Long other = find(publicId).getId();
        Long low = Math.min(me, other);
        users.lockById(low);
        Friendship f = friendships.findByUserLowAndUserHigh(low, Math.max(me, other))
                .filter(x -> !x.getRequesterId().equals(me))
                .orElseThrow(() -> new IllegalArgumentException("이미 없어진 친구 요청이에요."));
        if (!f.isAccepted()) accept(f, me);
    }

    private void accept(Friendship f, Long me) {
        f.accept();
        notifications.personal(f.getRequesterId(), NotificationType.FRIEND_ACCEPTED, "친구", me, null, "/friends");
    }

    /** 거절·요청 취소·친구 끊기. 상대에게 알리지 않는다. 끊으면 그 사람의 개인 채팅도 내 설정을 다시 따른다 */
    @Transactional
    public void remove(Long me, UUID publicId) {
        Long other = find(publicId).getId();
        Long low = Math.min(me, other), high = Math.max(me, other);
        if (friendships.deletePair(low, high) > 0) {
            if (me.equals(low)) dmRooms.closeLow(low, high);
            else dmRooms.closeHigh(low, high);
        }
    }

    /** 회원 탈퇴 */
    @Transactional
    public void removeAllFor(Long userId) {
        friendships.deleteAllOf(userId);
    }

    private User find(UUID publicId) {
        return users.findByPublicId(publicId.toString()).orElseThrow(() -> new UserNotFoundException(publicId));
    }
}
