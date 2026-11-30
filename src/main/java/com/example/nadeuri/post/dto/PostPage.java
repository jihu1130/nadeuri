package com.example.nadeuri.post.dto;

import java.util.List;

/** 이야기 목록 한 쪽 (page는 0부터) */
public record PostPage(List<PostRow> rows, int page, boolean hasNext) {
}
