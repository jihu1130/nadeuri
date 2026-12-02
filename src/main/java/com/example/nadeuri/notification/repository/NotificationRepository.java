package com.example.nadeuri.notification.repository;

import com.example.nadeuri.notification.domain.Notification;
import com.example.nadeuri.notification.domain.NotificationType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** 최근 것부터. 한 줄: [Notification, 모임 공개 UUID, 지금 모임 이름, 보낸 사람 닉네임] (없으면 null) */
    @Query("""
            SELECT n, g.publicId, g.title, u.nickname FROM Notification n
            LEFT JOIN Gathering g ON g.id = n.gatheringId
            LEFT JOIN User u ON u.id = n.actorUserId
            WHERE n.userId = :userId ORDER BY n.id DESC
            """)
    List<Object[]> findLatest(@Param("userId") Long userId, Pageable limit);

    long countByUserIdAndReadAtIsNull(Long userId);

    /** 같은 사람이 되풀이한 소식 (아직 안 읽은 것). 새 소식으로 바꿔 넣을 때 쓴다 */
    @Query("""
            SELECT n.id FROM Notification n WHERE n.userId = :userId AND n.gatheringId = :gatheringId
              AND n.actorUserId = :actorId AND n.type IN :types AND n.readAt IS NULL
            """)
    List<Long> findUnreadIds(@Param("userId") Long userId, @Param("gatheringId") Long gatheringId,
                             @Param("actorId") Long actorId, @Param("types") Collection<NotificationType> types);

    @Query("""
            SELECT n.id FROM Notification n WHERE n.userId = :userId AND n.actorUserId = :actorId
              AND n.type = :type AND n.link = :link AND n.readAt IS NULL
            """)
    List<Long> findUnreadIdsByLink(@Param("userId") Long userId, @Param("actorId") Long actorId,
                                   @Param("type") NotificationType type, @Param("link") String link);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.link = :link")
    int deleteByLink(@Param("link") String link);

    @Query("SELECT n.id FROM Notification n WHERE n.userId = :userId AND n.createdAt < :before")
    List<Long> findOldIds(@Param("userId") Long userId, @Param("before") LocalDateTime before);

    /** 번호를 먼저 찾고 번호로 지운다: 조건으로 바로 지우면 InnoDB가 빈 구간까지 잠가 동시에 넣는 사람끼리 교착될 수 있다 */
    @Modifying
    @Query("DELETE FROM Notification n WHERE n.id IN :ids")
    int deleteByIds(@Param("ids") Collection<Long> ids);

    @Modifying
    @Query("UPDATE Notification n SET n.readAt = :now WHERE n.userId = :userId AND n.id = :id AND n.readAt IS NULL")
    int markRead(@Param("userId") Long userId, @Param("id") Long id, @Param("now") LocalDateTime now);

    @Modifying
    @Query("UPDATE Notification n SET n.readAt = :now WHERE n.userId = :userId AND n.id <= :upTo AND n.readAt IS NULL")
    int markAllRead(@Param("userId") Long userId, @Param("upTo") Long upTo, @Param("now") LocalDateTime now);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.userId = :userId AND n.id = :id")
    int deleteOne(@Param("userId") Long userId, @Param("id") Long id);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.userId = :userId AND n.id <= :upTo")
    int deleteUpTo(@Param("userId") Long userId, @Param("upTo") Long upTo);

    /** 그 사람이 보낸 개인 소식 (친구 요청, 태그, 댓글 등 모임과 상관없는 것). 모임 소식은 차단해도 남긴다 */
    @Query("SELECT n.id FROM Notification n WHERE n.userId = :userId AND n.actorUserId = :actorId AND n.gatheringId IS NULL")
    List<Long> findPersonalIdsFrom(@Param("userId") Long userId, @Param("actorId") Long actorId);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.userId = :userId")
    int deleteAllOf(@Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.gatheringId = :gatheringId")
    int deleteByGathering(@Param("gatheringId") Long gatheringId);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.gatheringId = :gatheringId AND n.actorUserId = :actorId AND n.type = :type")
    int deleteByActor(@Param("gatheringId") Long gatheringId, @Param("actorId") Long actorId,
                      @Param("type") NotificationType type);
}
