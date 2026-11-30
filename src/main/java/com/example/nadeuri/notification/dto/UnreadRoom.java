package com.example.nadeuri.notification.dto;

import java.time.LocalDateTime;

/**
 * 안 읽은 메시지가 있는 채팅방 하나 (상단 종 목록, 내 모임 배지).
 * gatheringId는 모임의 공개 UUID, mentioned는 안 읽은 메시지 가운데 나를 부른 것이 있는지.
 */
public record UnreadRoom(
        String gatheringId,
        String title,
        String emoji,
        long count,
        boolean mentioned,
        String lastNickname,
        String lastContent,
        LocalDateTime lastAt
) {
}
