package com.example.nadeuri.report.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 신고할 수 있는 것 */
@Getter
@RequiredArgsConstructor
public enum ReportTarget {
    POST("이야기 글"),
    COMMENT("댓글"),
    USER("회원"),
    GATHERING("모임"),
    CHAT("모임 채팅 메시지"),
    DM("개인 채팅 메시지");

    private final String label;
}
