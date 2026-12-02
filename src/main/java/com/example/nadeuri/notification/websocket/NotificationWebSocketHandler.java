package com.example.nadeuri.notification.websocket;

import com.example.nadeuri.chat.dto.ChatMessageView;
import com.example.nadeuri.chat.service.ChatService;
import com.example.nadeuri.dm.dto.DmChanged;
import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.notification.dto.NotificationChanged;
import com.example.nadeuri.notification.dto.NotificationView;
import com.example.nadeuri.notification.dto.UnreadRoom;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.notification.service.UnreadService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * 로그인한 회원의 알림 연결: /ws/notifications (어느 화면에서든 하나, 서버 → 화면 방향만 쓴다)
 * <ul>
 *   <li>연결되면, 그리고 안 읽은 메시지가 바뀔 때마다 {"type":"unread","rooms":[UnreadRoom, ...]}.
 *       연결할 때와 알림창 소식이 바뀔 때만 "alerts","alertUnread"도 함께 (채팅마다 소식을 다시 읽지 않게).
 *       "alerts":[NotificationView, ...],"alertUnread":N (alerts는 알림창 소식 최근 30개, alertUnread는 안 읽은 전체 수)</li>
 *   <li>새 소식 때문이면 "alert":NotificationView가 함께 간다</li>
 *   <li>새 메시지 때문이면 "message":{"id","gatheringId","nickname","content","mentioned"}가 함께 간다</li>
 * </ul>
 * 주기적으로 묻는 방식(폴링)을 쓰지 않는 이유: 요청이 올 때마다 로그인 세션(30분)이 늘어나 자동 로그아웃이 안 된다.
 * 알림 보내기는 별도 스레드에서 해서, 느린 연결이 있어도 채팅이 늦어지지 않는다.
 * 연결 목록은 이 서버 메모리에만 있다 (서버가 여러 대가 되면 바꿔야 함).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationWebSocketHandler extends TextWebSocketHandler {

    private final UnreadService unreadService;
    private final NotificationService notificationService;
    private final ChatService chatService;
    private final ObjectMapper objectMapper;

    /** 회원 id → 그 회원이 열어 둔 화면들 */
    private final Map<Long, Set<WebSocketSession>> connections = new ConcurrentHashMap<>();

    /** 스레드 하나라서 보낸 순서가 지켜진다 (옛 숫자가 새 숫자를 덮지 않게) */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "notifications");
        t.setDaemon(true);
        return t;
    });

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession raw) throws Exception {
        if (!(raw.getPrincipal() instanceof Authentication auth) || !(auth.getPrincipal() instanceof LoginUser user)) {
            raw.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        WebSocketSession session = new ConcurrentWebSocketSessionDecorator(raw, 5_000, 64 * 1024);
        // compute 안에서 넣고 빼서, 마지막 연결이 닫히는 순간 새 연결이 사라지지 않게 한다
        connections.compute(user.getId(), (k, set) -> {
            Set<WebSocketSession> s = set == null ? ConcurrentHashMap.newKeySet() : set;
            s.add(session);
            return s;
        });
        Long id = user.getId();
        run(() -> push(id, unreadService.rooms(id), null, null, true));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession raw, CloseStatus status) {
        for (Long userId : connections.keySet()) {
            connections.computeIfPresent(userId, (k, set) -> {
                set.removeIf(s -> s.getId().equals(raw.getId()));
                return set.isEmpty() ? null : set;
            });
        }
    }

    /** 새 메시지: 보낸 사람을 뺀 참여자에게 알린다 */
    public void newMessage(Long gatheringId, Long senderId, String gatheringPublicId, ChatMessageView m) {
        run(() -> {
            Set<Long> blockers = chatService.blockersOf(senderId);
            for (Long userId : chatService.members(gatheringId)) {
                if (userId.equals(senderId) || blockers.contains(userId) || !connections.containsKey(userId)) continue;
                List<UnreadRoom> rooms = unreadService.rooms(userId);
                // 그새 읽었거나 이 방 알림을 껐으면 숫자만 보내고 알림은 띄우지 않는다
                boolean mentioned = m.mentions().contains(chatService.userPublicId(userId));
                boolean alert = rooms.stream().anyMatch(r -> r.gatheringId().equals(gatheringPublicId)
                        && r.notifyLevel().alerts(mentioned));
                Map<String, Object> message = null;
                if (alert) {
                    message = new LinkedHashMap<>();
                    message.put("id", m.id());
                    message.put("gatheringId", gatheringPublicId);
                    message.put("nickname", m.nickname());
                    message.put("content", m.content());
                    message.put("mentioned", mentioned);
                }
                push(userId, rooms, message);
            }
        });
    }

    /** 개인 채팅: 두 사람의 열린 화면에 {"type":"dm"}을 보내고, 받는 사람에게는 안 읽은 수와 알림도 보낸다 */
    @TransactionalEventListener
    public void onDmChanged(DmChanged e) {
        run(() -> {
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("type", "dm");
            frame.put("roomId", e.roomId());
            frame.put("event", e.event());
            frame.put("message", e.message());
            deliver(e.senderId(), frame);
            deliver(e.receiverId(), frame);
            if (!connections.containsKey(e.receiverId())) return;
            List<UnreadRoom> rooms = unreadService.rooms(e.receiverId());
            Map<String, Object> message = null;
            if ("message".equals(e.event()) && rooms.stream().anyMatch(r -> r.gatheringId().equals(e.roomId()))) {
                message = new LinkedHashMap<>();
                message.put("id", "dm" + e.message().id());
                message.put("gatheringId", e.roomId());
                message.put("nickname", e.senderName());
                message.put("content", e.message().content());
                message.put("mentioned", false);
            }
            push(e.receiverId(), rooms, message);
        });
    }

    /** 알림창 소식이 생기거나 읽음·삭제됨 (DB 저장이 끝난 뒤에 불린다) */
    @TransactionalEventListener
    public void onNotificationChanged(NotificationChanged e) {
        run(() -> {
            if (connections.containsKey(e.userId())) push(e.userId(), unreadService.rooms(e.userId()), null, e.newId(), true);
        });
    }

    /** 메시지가 지워지거나 고쳐짐: 참여자들의 안 읽은 수를 다시 보낸다 */
    public void changed(Long gatheringId) {
        run(() -> {
            for (Long userId : chatService.members(gatheringId)) {
                if (connections.containsKey(userId)) push(userId, unreadService.rooms(userId), null);
            }
        });
    }

    /** 이 회원의 안 읽은 수를 다시 보낸다 (연결했을 때, 읽었을 때) */
    public void refresh(Long userId) {
        run(() -> {
            if (connections.containsKey(userId)) push(userId, unreadService.rooms(userId), null);
        });
    }

    private void run(Runnable task) {
        try {
            worker.execute(() -> {
                try {
                    task.run();
                } catch (Exception e) {
                    log.warn("알림을 보내지 못함: {}", e.toString());
                }
            });
        } catch (RejectedExecutionException ignored) {
            // 서버가 꺼지는 중
        }
    }

    private void push(Long userId, List<UnreadRoom> rooms, Map<String, Object> message) {
        push(userId, rooms, message, null, false);
    }

    /** withAlerts: 알림창 소식(최근 30개, 안 읽은 수)도 담을지. 채팅 메시지마다 다시 읽지 않도록 연결할 때와 소식이 바뀔 때만 */
    private void push(Long userId, List<UnreadRoom> rooms, Map<String, Object> message, Long newAlertId, boolean withAlerts) {
        if (!connections.containsKey(userId)) return;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "unread");
        payload.put("rooms", rooms);
        if (withAlerts) {
            List<NotificationView> alerts = notificationService.latest(userId);
            payload.put("alerts", alerts);
            payload.put("alertUnread", notificationService.unreadCount(userId));
            alerts.stream().filter(a -> a.id().equals(newAlertId) && !a.read()).findFirst()
                .ifPresent(a -> payload.put("alert", a));
        }
        if (message != null) payload.put("message", message);
        deliver(userId, payload);
    }

    /** 이 회원의 열린 화면 모두에 보낸다 */
    private void deliver(Long userId, Map<String, Object> payload) {
        Set<WebSocketSession> sessions = connections.get(userId);
        if (sessions == null) return;
        TextMessage text;
        try {
            text = new TextMessage(objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.warn("알림을 만들지 못함: {}", e.toString());
            return;
        }
        for (WebSocketSession s : sessions) {
            try {
                if (s.isOpen()) s.sendMessage(text);
            } catch (Exception e) {
                // 끊긴 연결 하나 때문에 다른 화면이 못 받으면 안 된다. 닫히면 afterConnectionClosed가 정리한다
                try {
                    s.close(CloseStatus.SESSION_NOT_RELIABLE);
                } catch (Exception ignored) {
                    // 이미 닫힌 연결
                }
            }
        }
    }
}
