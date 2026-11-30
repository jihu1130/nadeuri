package com.example.nadeuri.post.repository;

import com.example.nadeuri.post.domain.PostTag;
import com.example.nadeuri.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PostTagRepository extends JpaRepository<PostTag, PostTag.Key> {

    List<PostTag> findByPostId(Long postId);

    /** 지금 태그된 사람들 (스스로 뺀 사람 제외) */
    @Query("SELECT u FROM PostTag t JOIN User u ON u.id = t.userId WHERE t.postId = :postId AND t.removed = false ORDER BY u.nickname, u.id")
    List<User> findTagged(@Param("postId") Long postId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM PostTag t WHERE t.postId = :postId")
    int deleteByPost(@Param("postId") Long postId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM PostTag t WHERE t.userId = :userId")
    int deleteAllOf(@Param("userId") Long userId);
}
