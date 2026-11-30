package com.example.nadeuri.post.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 이야기 글 종류 */
@Getter
@RequiredArgsConstructor
public enum PostCategory {
    PLACE("공간 소개"),
    REVIEW("공간 후기"),
    TRADE("중고거래");

    private final String label;
}
