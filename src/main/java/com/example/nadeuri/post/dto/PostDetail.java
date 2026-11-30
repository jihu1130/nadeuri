package com.example.nadeuri.post.dto;

import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.post.domain.Post;
import com.example.nadeuri.post.domain.PostPhoto;
import com.example.nadeuri.user.domain.User;

import java.util.List;

/**
 * 이야기 글 화면.
 * @param gathering  연결한 모임 (없거나 지워졌으면 null)
 * @param mine       내 글
 * @param taggedMe   내가 태그됨 (스스로 뺄 수 있음)
 * @param canComment 댓글을 쓸 수 있음 (로그인, 글쓴이와 차단 관계 아님)
 */
public record PostDetail(Post post, User author, Gathering gathering, List<PostPhoto> photos, List<User> tagged,
                         List<CommentView> comments, long likes, boolean liked,
                         boolean mine, boolean taggedMe, boolean canComment) {
}
