package com.example.nadeuri.user.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 개인 채팅을 누구에게서 받을지 (users.dm_policy) */
@Getter
@RequiredArgsConstructor
public enum DmPolicy {
    ANYONE("누구나"),
    FRIENDS("친구만");

    private final String label;
}
