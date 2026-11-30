package com.example.nadeuri.dm.dto;

import java.time.LocalDateTime;

/** 화면으로 보내는 개인 채팅 메시지. senderId는 보낸 사람의 공개 UUID */
public record DmMessageView(Long id, String senderId, String content, LocalDateTime createdAt, boolean deleted) {
}
