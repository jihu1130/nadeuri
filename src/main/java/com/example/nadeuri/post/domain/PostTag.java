package com.example.nadeuri.post.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 함께한 사람 태그. 태그된 사람이 스스로 빼면 removed로 남겨 다시 태그하지 못하게 한다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@IdClass(PostTag.Key.class)
@Table(name = "post_tag", indexes = @Index(name = "idx_post_tag_user", columnList = "user_id"))
public class PostTag {

    @Id
    @Column(name = "post_id")
    private Long postId;

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false)
    private boolean removed;

    public PostTag(Long postId, Long userId) {
        this.postId = postId;
        this.userId = userId;
    }

    public void remove() {
        this.removed = true;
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
