package com.example.nadeuri.report.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 신고할 대상이 없거나 볼 수 없음, 관리자가 아님. 있는지 알 수 없게 모두 404 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ReportNotFoundException extends RuntimeException {
    public ReportNotFoundException() {
        super("찾을 수 없습니다.");
    }
}
