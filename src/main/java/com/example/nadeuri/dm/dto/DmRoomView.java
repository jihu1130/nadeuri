package com.example.nadeuri.dm.dto;

import java.time.LocalDateTime;

/** 개인 채팅 목록 한 줄 */
public record DmRoomView(String publicId, String nickname, String tag, String profileImageUrl,
                         String lastText, LocalDateTime lastAt) {
    public String initial() {
        return nickname == null || nickname.isBlank() ? "?" : nickname.substring(0, 1);
    }
}
