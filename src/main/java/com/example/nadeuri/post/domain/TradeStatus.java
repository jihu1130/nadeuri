package com.example.nadeuri.post.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 거래 글 상태 */
@Getter
@RequiredArgsConstructor
public enum TradeStatus {
    SELLING("판매 중"),
    RESERVED("예약 중"),
    SOLD("거래 완료");

    private final String label;
}
