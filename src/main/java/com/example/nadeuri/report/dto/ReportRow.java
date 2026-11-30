package com.example.nadeuri.report.dto;

import com.example.nadeuri.report.domain.Report;
import com.example.nadeuri.user.domain.User;

/** 관리자 화면의 신고 한 줄. resolved는 신고된 회원이 지금까지 조치받은 횟수 */
public record ReportRow(Report report, User reporter, User target, long resolved) {
}
