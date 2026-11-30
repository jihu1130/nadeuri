package com.example.nadeuri.report.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 신고 이유 */
@Getter
@RequiredArgsConstructor
public enum ReportReason {
    ABUSE("욕설·비방·괴롭힘"),
    SEXUAL("음란·성희롱"),
    SCAM("사기·허위 거래"),
    PRIVACY("개인정보 노출"),
    SPAM("광고·도배"),
    OTHER("그 밖의 문제");

    private final String label;
}
