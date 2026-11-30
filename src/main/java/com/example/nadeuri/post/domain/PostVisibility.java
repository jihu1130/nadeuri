package com.example.nadeuri.post.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 이야기 글 공개 범위 */
@Getter
@RequiredArgsConstructor
public enum PostVisibility {
    PUBLIC("누구나"),
    FRIENDS("친구만"),
    PRIVATE("나만 보기");

    private final String label;
}
