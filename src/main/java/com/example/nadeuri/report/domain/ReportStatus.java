package com.example.nadeuri.report.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 신고 처리 상태 */
@Getter
@RequiredArgsConstructor
public enum ReportStatus {
    OPEN("처리 전"),
    RESOLVED("조치함"),
    DISMISSED("문제없음");

    private final String label;
}
