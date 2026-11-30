package com.example.nadeuri.post.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 좋아요 한 건 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@IdClass(PostLike.Key.class)
@Table(name = "post_like", indexes = @Index(name = "idx_post_like_user", columnList = "user_id"))
public class PostLike {

    @Id
    @Column(name = "post_id")
    private Long postId;

    @Id
    @Column(name = "user_id")
    private Long userId;

    public PostLike(Long postId, Long userId) {
        this.postId = postId;
        this.userId = userId;
    }

    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long postId;
        private Long userId;

        public Key(Long postId, Long userId) {
            this.postId = postId;
            this.userId = userId;
        }
    }
}
