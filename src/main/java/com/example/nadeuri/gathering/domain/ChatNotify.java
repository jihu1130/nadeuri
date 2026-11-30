package com.example.nadeuri.gathering.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 채팅방마다 고르는 알림 (participant.chat_notify) */
@Getter
@RequiredArgsConstructor
public enum ChatNotify {
    ALL("전체"),
    MENTIONS("나를 부를 때만"),
    OFF("끄기");

    private final String label;

    /** 새 메시지를 알릴지 */
    public boolean alerts(boolean mentioned) {
        return this == ALL || (this == MENTIONS && mentioned);
    }
}
