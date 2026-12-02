package com.example.nadeuri.post.repository;

import com.example.nadeuri.post.domain.PostPhoto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PostPhotoRepository extends JpaRepository<PostPhoto, Long> {

    List<PostPhoto> findByPostIdOrderByPositionAscIdAsc(Long postId);

    /** 사진 주소로 그 사진이 붙은 글 찾기 (V22 idx_post_photo_url) */
    java.util.Optional<PostPhoto> findFirstByUrl(String url);
}
