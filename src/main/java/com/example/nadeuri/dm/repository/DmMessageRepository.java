package com.example.nadeuri.dm.repository;

import com.example.nadeuri.dm.domain.DmMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DmMessageRepository extends JpaRepository<DmMessage, Long> {

    List<DmMessage> findByRoomIdAndIdLessThanOrderByIdDesc(Long roomId, Long beforeId, Pageable limit);

    List<DmMessage> findByRoomIdAndIdGreaterThanOrderByIdAsc(Long roomId, Long afterId, Pageable limit);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM DmMessage m WHERE m.roomId IN (SELECT r.id FROM DmRoom r WHERE r.userLow = :userId OR r.userHigh = :userId)")
    int deleteAllOf(@Param("userId") Long userId);
}
