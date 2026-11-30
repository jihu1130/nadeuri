package com.example.nadeuri.post.repository;

import com.example.nadeuri.post.domain.PostLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostLikeRepository extends JpaRepository<PostLike, PostLike.Key> {

    long countByPostId(Long postId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM PostLike l WHERE l.postId = :postId AND l.userId = :userId")
    int deleteOne(@Param("postId") Long postId, @Param("userId") Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM PostLike l WHERE l.postId = :postId")
    int deleteByPost(@Param("postId") Long postId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM PostLike l WHERE l.userId = :userId")
    int deleteAllOf(@Param("userId") Long userId);
}
