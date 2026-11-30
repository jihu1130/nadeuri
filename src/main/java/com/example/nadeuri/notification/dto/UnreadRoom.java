package com.example.nadeuri.notification.dto;

import com.example.nadeuri.gathering.domain.ChatNotify;

import java.time.LocalDateTime;

/**
 * 안 읽은 메시지가 있는 채팅방 하나 (상단 종 목록, 내 모임 배지).
 * gatheringId는 모임의 공개 UUID(개인 채팅이면 그 방의 공개 UUID), url은 그 채팅방 주소, mentioned는 안 읽은 메시지 가운데 나를 부른 것이 있는지.
 * notifyLevel은 이 방의 알림 설정, alertCount는 그 설정에서 종 숫자에 넣을 수 (전체=count, 나를 부를 때만=나를 부른 수, 끄기=0).
 */
public record UnreadRoom(
        String gatheringId,
        String url,
        String title,
        String emoji,
        long count,
        boolean mentioned,
        ChatNotify notifyLevel,
        long alertCount,
        String lastNickname,
        String lastContent,
        LocalDateTime lastAt
) {
}
