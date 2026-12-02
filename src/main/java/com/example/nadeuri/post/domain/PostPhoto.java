package com.example.nadeuri.post.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 이야기 사진 (글마다 PHOTO_MAX장) */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "post_photo", indexes = {
        @Index(name = "idx_post_photo_post", columnList = "post_id, position"),
        @Index(name = "idx_post_photo_url", columnList = "url")})
public class PostPhoto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false, length = 200)
    private String url;

    public PostPhoto(Long postId, int position, String url) {
        this.postId = postId;
        this.position = position;
        this.url = url;
    }

    public void moveTo(int position) {
        this.position = position;
    }
}
