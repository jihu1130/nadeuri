package com.example.nadeuri.post.repository;

import com.example.nadeuri.post.domain.Post;
import com.example.nadeuri.post.domain.PostCategory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PostRepository extends JpaRepository<Post, Long> {

    Optional<Post> findByPublicId(String publicId);

    List<Post> findByAuthorId(Long authorId);

    long countByAuthorIdAndCreatedAtAfter(Long authorId, LocalDateTime after);

    /**
     * 보는 사람(me, 로그인 안 했으면 -1)에게 보이는 글, 최근 순.
     * 한 줄: [Post, 글쓴이 User, 좋아요 수, 댓글 수, 첫 사진 주소(없으면 null)]
     * - 공개 글, 내 글, 친구의 "친구만" 글. 내가 차단한 사람의 글은 뺀다
     * - author가 0이면 모든 사람. like는 이미 소문자 + %로 감싸고 !로 이스케이프한 값
     */
    @Query("""
            SELECT p, u,
                   (SELECT COUNT(l) FROM PostLike l WHERE l.postId = p.id),
                   (SELECT COUNT(c) FROM PostComment c WHERE c.postId = p.id),
                   (SELECT MIN(ph.url) FROM PostPhoto ph WHERE ph.postId = p.id AND ph.position = 0)
            FROM Post p JOIN User u ON u.id = p.authorId
            WHERE p.category IN :categories
              AND (:author = 0L OR p.authorId = :author)
              AND (LOWER(p.title) LIKE :like ESCAPE '!' OR LOWER(p.content) LIKE :like ESCAPE '!'
                   OR LOWER(COALESCE(p.placeName, '')) LIKE :like ESCAPE '!')
              AND (p.visibility = com.example.nadeuri.post.domain.PostVisibility.PUBLIC OR p.authorId = :me
                   OR (p.visibility = com.example.nadeuri.post.domain.PostVisibility.FRIENDS AND EXISTS (
                        SELECT 1 FROM Friendship f WHERE f.accepted = true
                          AND ((f.userLow = :me AND f.userHigh = p.authorId) OR (f.userHigh = :me AND f.userLow = p.authorId)))))
              AND NOT EXISTS (SELECT 1 FROM UserBlock b WHERE b.userId = :me AND b.blockedUserId = p.authorId)
            ORDER BY p.id DESC
            """)
    List<Object[]> search(@Param("me") long me, @Param("categories") Collection<PostCategory> categories,
                          @Param("author") long author, @Param("like") String like, Pageable page);

    /** 모임을 지울 때: 글은 남기고 연결만 푼다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Post p SET p.gatheringId = NULL WHERE p.gatheringId = :gatheringId")
    int unlinkGathering(@Param("gatheringId") Long gatheringId);
}
