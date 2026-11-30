package com.example.nadeuri.report.dto;

/** 관리자가 모임 채팅 메시지를 지움 (저장이 끝난 뒤 열린 채팅방에 알린다) */
public record ChatMessageRemoved(Long gatheringId, Long messageId) {
}
