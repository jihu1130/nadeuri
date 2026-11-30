package com.example.nadeuri.post.dto;

import java.time.LocalDateTime;

/** 댓글 한 줄. userId는 화면에서 "내 댓글인지" 볼 때만 쓰고 내보내지 않는다 */
public record CommentView(Long id, Long userId, String publicId, String nickname, String profileImageUrl,
                          String content, LocalDateTime createdAt) {
    public String initial() {
        return nickname == null || nickname.isBlank() ? "?" : nickname.substring(0, 1);
    }
}
