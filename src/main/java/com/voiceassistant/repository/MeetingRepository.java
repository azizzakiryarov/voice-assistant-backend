package com.voiceassistant.repository;

import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.Meeting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MeetingRepository extends JpaRepository<Meeting, Long> {
    List<Meeting> findAllByOwnerId(Long ownerId);

    Optional<Meeting> findByIdAndOwnerId(Long id, Long ownerId);

    List<Meeting> findAllByOwnerIdAndAreaAndGoogleEventIdIn(Long ownerId, ItemArea area, Collection<String> googleEventIds);

    @Query("""
            select meeting from Meeting meeting
            where meeting.owner.id = :ownerId and meeting.area = :area and meeting.googleEventId is null
              and meeting.startTimestamp < :until and meeting.endTimestamp > :from
            """)
    List<Meeting> findSavedOnlyInThePlanner(
            @Param("ownerId") Long ownerId,
            @Param("area") ItemArea area,
            @Param("from") LocalDateTime from,
            @Param("until") LocalDateTime until);

    boolean existsByIdAndOwnerId(Long id, Long ownerId);
}
