package com.example.nadeuri.report.dto;

import com.example.nadeuri.report.domain.ReportTarget;

/** 신고하려는 것: 그 순번 id, 쓴 사람, 지금 내용, 주소 */
public record ReportSubject(ReportTarget type, Long targetId, Long userId, String content, String link) {
}
