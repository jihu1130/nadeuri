package com.example.nadeuri.post.repository;

import com.example.nadeuri.post.domain.PostComment;
import com.example.nadeuri.post.dto.CommentView;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PostCommentRepository extends JpaRepository<PostComment, Long> {

    /** 댓글 (오래된 순, 보는 사람이 차단한 사람 제외) */
    @Query("""
            SELECT new com.example.nadeuri.post.dto.CommentView(
                       c.id, u.id, u.publicId, u.nickname, u.profileImageUrl, c.content, c.createdAt)
            FROM PostComment c JOIN User u ON u.id = c.userId
            WHERE c.postId = :postId
              AND NOT EXISTS (SELECT 1 FROM UserBlock b WHERE b.userId = :me AND b.blockedUserId = c.userId)
            ORDER BY c.id
            """)
    List<CommentView> findViews(@Param("postId") Long postId, @Param("me") long me);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM PostComment c WHERE c.postId = :postId")
    int deleteByPost(@Param("postId") Long postId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM PostComment c WHERE c.userId = :userId")
    int deleteAllOf(@Param("userId") Long userId);
}
