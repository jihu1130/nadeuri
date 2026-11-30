package com.example.nadeuri.notification.service;

import com.example.nadeuri.chat.domain.ChatMessage;
import com.example.nadeuri.chat.repository.ChatMessageRepository;
import com.example.nadeuri.gathering.domain.ActivityTag;
import com.example.nadeuri.gathering.domain.ChatNotify;
import com.example.nadeuri.notification.dto.UnreadRoom;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    /** 안 읽은 메시지가 있는 방들. 나를 부른 방 먼저, 그다음 최근 순 */
    public List<UnreadRoom> rooms(Long userId) {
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
                    return new UnreadRoom((String) r[0], (String) r[1], ((ActivityTag) r[2]).getEmoji(),
                            (Long) r[3], (Long) r[4] > 0, (ChatNotify) r[6], alertCount((ChatNotify) r[6], (Long) r[3], (Long) r[4]),
                            names.get(m.getUserId()), m.getContent(), m.getCreatedAt());
                })
                .sorted(Comparator.comparing(UnreadRoom::mentioned).thenComparing(UnreadRoom::lastAt).reversed())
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
