package com.example.nadeuri.user.service;

import com.example.nadeuri.notification.repository.NotificationRepository;
import com.example.nadeuri.friend.repository.FriendshipRepository;
import com.example.nadeuri.notification.dto.NotificationChanged;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.domain.UserBlock;
import com.example.nadeuri.user.exception.UserNotFoundException;
import com.example.nadeuri.user.repository.UserBlockRepository;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 사용자 차단. 차단하면 모든 채팅방에서 그 사람의 메시지·입력 중 표시·멘션·알림이 나에게 오지 않는다.
 * 한쪽 방향이고 상대에게 알리지 않는다. 상대는 내 글을 계속 볼 수 있다.
 * 이야기 글과 댓글도 보이지 않고, 차단한 사이에는 댓글과 거래 문의도 할 수 없다.
 * 친구였으면 친구에서도 빠지고, 서로 개인 채팅과 친구 요청을 보낼 수 없다.
 * 모임 참여나 모임 소식(참여·후기)은 막지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserBlockService {

    private final UserBlockRepository blocks;
    private final UserRepository users;
    private final FriendshipRepository friendships;
    private final NotificationRepository notifications;
    private final ApplicationEventPublisher events;

    /**
     * 차단하기. 이미 차단했으면 그대로 둔다.
     * 같은 사람이 동시에 두 번 눌러도 한 줄만 남도록 회원 행을 잠그고 확인한다.
     * @throws UserNotFoundException    없는 회원
     * @throws IllegalArgumentException 나 자신
     */
    @Transactional
    public void block(Long userId, UUID targetPublicId) {
        User target = find(targetPublicId);
        if (target.getId().equals(userId)) {
            throw new IllegalArgumentException("나를 차단할 수는 없어요.");
        }
        users.lockById(userId);
        if (blocks.existsById(new UserBlock.Key(userId, target.getId()))) return;
        blocks.save(new UserBlock(userId, target.getId()));
        friendships.deletePair(Math.min(userId, target.getId()), Math.max(userId, target.getId()));   // 친구·친구 요청도 끝난다
        // 그 사람에게서 받은 개인 소식(친구 요청·태그·댓글)도 지운다. 모임 소식은 막지 않으므로 남긴다
        List<Long> old = notifications.findPersonalIdsFrom(userId, target.getId());
        if (!old.isEmpty()) notifications.deleteByIds(old);
        events.publishEvent(new NotificationChanged(userId, null));   // 안 읽은 수에서 그 사람 글을 뺀다
    }

    @Transactional
    public void unblock(Long userId, UUID targetPublicId) {
        if (blocks.deleteOne(userId, find(targetPublicId).getId()) > 0) {
            events.publishEvent(new NotificationChanged(userId, null));
        }
    }

    public boolean isBlocked(Long userId, Long targetId) {
        return blocks.existsById(new UserBlock.Key(userId, targetId));
    }

    public List<User> blockedUsers(Long userId) {
        return blocks.findBlockedUsers(userId);
    }

    /** 회원 탈퇴: 차단한 기록과 차단당한 기록 */
    @Transactional
    public void removeAllFor(Long userId) {
        blocks.deleteAllOf(userId);
    }

    private User find(UUID publicId) {
        return users.findByPublicId(publicId.toString()).orElseThrow(() -> new UserNotFoundException(publicId));
    }
}
