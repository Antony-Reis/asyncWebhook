package com.mercury.process.database.repository;

import com.mercury.process.database.model.EventProcessEntity;
import com.mercury.process.database.model.EventStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface EventProcessRepository extends JpaRepository<EventProcessEntity, UUID> {

    Optional<EventProcessEntity> findByEventId(UUID eventId);

    List<EventProcessEntity> findByStatus(EventStatus status);

    boolean existsByEventId(UUID eventId);

    List<EventProcessEntity> findByReceivedAtBetween(Instant startDate, Instant endDate);
}
