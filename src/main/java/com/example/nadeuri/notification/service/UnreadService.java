package com.example.nadeuri.notification.service;

import com.example.nadeuri.chat.domain.ChatMessage;
import com.example.nadeuri.chat.repository.ChatMessageRepository;
import com.example.nadeuri.dm.domain.DmMessage;
import com.example.nadeuri.dm.repository.DmMessageRepository;
import com.example.nadeuri.dm.repository.DmRoomRepository;
import com.example.nadeuri.gathering.domain.ActivityTag;
import com.example.nadeuri.gathering.domain.ChatNotify;
import com.example.nadeuri.notification.dto.UnreadRoom;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 회원의 안 읽은 채팅 메시지 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UnreadService {

    private final ChatMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final DmRoomRepository dmRoomRepository;
    private final DmMessageRepository dmMessageRepository;

    /** 안 읽은 메시지가 있는 방들. 나를 부른 방 먼저, 그다음 최근 순 */
    public List<UnreadRoom> rooms(Long userId) {
        List<UnreadRoom> all = new ArrayList<>(gatheringRooms(userId));
        all.addAll(dmRooms(userId));
        all.sort(Comparator.comparing(UnreadRoom::mentioned).thenComparing(UnreadRoom::lastAt).reversed());
        return all;
    }

    /** 안 읽은 개인 채팅 */
    private List<UnreadRoom> dmRooms(Long userId) {
        List<Object[]> rows = dmRoomRepository.countUnread(userId);
        if (rows.isEmpty()) return List.of();
        // 방마다 따로 찾지 않고 마지막 메시지를 한 번에 가져온다 (N+1 방지)
        Map<Long, DmMessage> last = dmMessageRepository.findAllById(rows.stream().map(r -> (Long) r[3]).toList())
                .stream().collect(Collectors.toMap(DmMessage::getId, Function.identity()));
        return rows.stream()
                .filter(r -> last.containsKey((Long) r[3]))
                .map(r -> { DmMessage m = last.get((Long) r[3]); return new UnreadRoom(
                        (String) r[0], "/messages/" + r[0], (String) r[1], "✉️", (Long) r[2], false,
                        ChatNotify.ALL, (Long) r[2], (String) r[1], m.getContent(), m.getCreatedAt()); })
                .toList();
    }

    private List<UnreadRoom> gatheringRooms(Long userId) {
        List<Object[]> rows = messageRepository.countUnread(userId);
        if (rows.isEmpty()) return List.of();
        Map<Long, ChatMessage> last = messageRepository.findAllById(rows.stream().map(r -> (Long) r[5]).toList())
                .stream().collect(Collectors.toMap(ChatMessage::getId, Function.identity()));
        Map<Long, String> names = userRepository.findAllById(last.values().stream().map(ChatMessage::getUserId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, User::getNickname));
        return rows.stream()
                .filter(r -> last.containsKey((Long) r[5]))
                .map(r -> {
                    ChatMessage m = last.get((Long) r[5]);
                    return new UnreadRoom((String) r[0], "/gatherings/" + r[0] + "/chat", (String) r[1], ((ActivityTag) r[2]).getEmoji(),
                            (Long) r[3], (Long) r[4] > 0, (ChatNotify) r[6], alertCount((ChatNotify) r[6], (Long) r[3], (Long) r[4]),
                            names.get(m.getUserId()), m.getContent(), m.getCreatedAt());
                })
                .toList();
    }

    private static long alertCount(ChatNotify notify, long count, long mentions) {
        return switch (notify) {
            case ALL -> count;
            case MENTIONS -> mentions;
            case OFF -> 0;
        };
    }
}
