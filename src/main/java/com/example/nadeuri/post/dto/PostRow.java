package com.example.nadeuri.post.dto;

import com.example.nadeuri.post.domain.Post;
import com.example.nadeuri.user.domain.User;

/** 이야기 목록 한 칸 */
public record PostRow(Post post, User author, long likes, long comments, String photo) {
}
