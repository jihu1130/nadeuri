package com.example.nadeuri.notification.service;

import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.notification.domain.Notification;
import com.example.nadeuri.notification.domain.NotificationType;
import com.example.nadeuri.notification.dto.NotificationChanged;
import com.example.nadeuri.notification.dto.NotificationView;
import com.example.nadeuri.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import static com.example.nadeuri.notification.domain.NotificationType.*;

/**
 * 알림창(상단 종)의 소식. 모임·후기 서비스가 부르므로 이 서비스는 저장소만 쓴다 (서로 물리지 않게).
 * 소식은 부른 쪽과 같은 트랜잭션에 저장하고, 화면에는 저장이 끝난 뒤 보낸다 (NotificationWebSocketHandler).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

    /** 알림창에 보여 주는 최대 개수 */
    public static final int LIST_MAX = 30;
    /** 이보다 오래된 소식은 새 소식이 올 때 지운다 */
    static final int KEEP_DAYS = 60;

    private final NotificationRepository repository;
    private final ApplicationEventPublisher events;

    public List<NotificationView> latest(Long userId) {
        return repository.findLatest(userId, PageRequest.of(0, LIST_MAX)).stream()
                .map(r -> NotificationView.of((Notification) r[0], (String) r[1], (String) r[2], (String) r[3]))
                .toList();
    }

    public long unreadCount(Long userId) {
        return repository.countByUserIdAndReadAtIsNull(userId);
    }

    /** 누가 참여함 → 모임장에게. 같은 사람이 참여·취소를 되풀이하면 안 읽은 소식 하나만 남긴다 */
    @Transactional
    public void joined(Gathering g, Long hostId, Long actorId) {
        replace(hostId, JOINED, g, actorId, null, List.of(JOINED, LEFT));
    }

    @Transactional
    public void left(Gathering g, Long hostId, Long actorId) {
        replace(hostId, LEFT, g, actorId, null, List.of(JOINED, LEFT));
    }

    /** 시간·장소가 바뀜 → 바꾼 모임장을 뺀 참여자에게 */
    @Transactional
    public void updated(Gathering g, Collection<Long> members, Long hostId, String detail) {
        for (Long userId : members) add(userId, UPDATED, g.getId(), g.getTitle(), hostId, detail);
    }

    @Transactional
    public void hostTransferred(Gathering g, Long newHostId, Long oldHostId) {
        add(newHostId, HOST_TRANSFERRED, g.getId(), g.getTitle(), oldHostId, null);
    }

    @Transactional
    public void reviewed(Gathering g, Long hostId, Long actorId, int rating) {
        replace(hostId, REVIEWED, g, actorId, "★".repeat(rating), List.of(REVIEWED));
    }

    /** 후기를 지움 → 그 후기 소식도 지운다 */
    @Transactional
    public void reviewDeleted(Gathering g, Long actorId) {
        repository.deleteByActor(g.getId(), actorId, REVIEWED);
    }

    /** 모임이 지워짐: 그 모임의 소식을 지우고, 끝나기 전이었으면 참여자에게 알린다 (members가 비면 알리지 않음) */
    @Transactional
    public void gatheringDeleted(Gathering g, Collection<Long> members, Long hostId) {
        repository.deleteByGathering(g.getId());
        for (Long userId : members) add(userId, DELETED, null, g.getTitle(), hostId, null);
    }

    /** 모임이 아닌 소식 (친구, 이야기 글). 같은 사람이 같은 곳에서 되풀이하면 안 읽은 소식 하나만 남긴다 */
    @Transactional
    public void personal(Long userId, NotificationType type, String title, Long actorId, String detail, String link) {
        if (userId == null || userId.equals(actorId)) return;
        deleteIfAny(repository.findUnreadIdsByLink(userId, actorId, type, link));
        save(userId, new Notification(userId, type, title, actorId, detail, link));
    }

    /** 그 주소의 소식을 모두 지운다 (글이 지워짐) */
    @Transactional
    public void removeByLink(String link) {
        repository.deleteByLink(link);
    }

    /** 회원 탈퇴 */
    @Transactional
    public void removeAllFor(Long userId) {
        repository.deleteAllOf(userId);
    }

    @Transactional
    public void read(Long userId, Long id) {
        if (repository.markRead(userId, id, Times.now()) > 0) changed(userId, null);
    }

    /** upTo까지만: 화면에서 아직 못 본 새 소식까지 읽음이 되지 않게 */
    @Transactional
    public void readAll(Long userId, Long upTo) {
        if (repository.markAllRead(userId, upTo, Times.now()) > 0) changed(userId, null);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        if (repository.deleteOne(userId, id) > 0) changed(userId, null);
    }

    @Transactional
    public void deleteAll(Long userId, Long upTo) {
        if (repository.deleteUpTo(userId, upTo) > 0) changed(userId, null);
    }

    private void replace(Long userId, NotificationType type, Gathering g, Long actorId, String detail,
                         List<NotificationType> sameKinds) {
        if (userId == null) return;
        deleteIfAny(repository.findUnreadIds(userId, g.getId(), actorId, sameKinds));
        add(userId, type, g.getId(), g.getTitle(), actorId, detail);
    }

    private void add(Long userId, NotificationType type, Long gatheringId, String title, Long actorId, String detail) {
        if (userId == null || Objects.equals(userId, actorId)) return;   // 내가 한 일은 나에게 알리지 않는다
        save(userId, new Notification(userId, type, gatheringId, title, actorId, detail));
    }

    private void save(Long userId, Notification added) {
        LocalDateTime old = Times.now().minusDays(KEEP_DAYS);
        deleteIfAny(repository.findOldIds(userId, old));
        Notification n = repository.save(added);
        changed(userId, n.getId());
    }

    private void deleteIfAny(List<Long> ids) {
        if (!ids.isEmpty()) repository.deleteByIds(ids);
    }

    private void changed(Long userId, Long newId) {
        events.publishEvent(new NotificationChanged(userId, newId));
    }
}
