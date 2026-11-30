package com.example.nadeuri.dm.dto;

/**
 * 개인 채팅방에 새 메시지·삭제가 생김 (저장이 끝난 뒤 두 사람 화면에 보낸다).
 * @param event "message" 또는 "deleted"
 */
public record DmChanged(String roomId, Long senderId, Long receiverId, String event, DmMessageView message, String senderName) {
}
