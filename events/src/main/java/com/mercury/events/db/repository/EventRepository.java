package com.mercury.events.db.repository;

import com.mercury.events.db.entity.EventEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface EventRepository extends JpaRepository<EventEntity, UUID> {

    List<EventEntity> findByEventType(String eventType);

    Page<EventEntity> findByEventType(String eventType, Pageable pageable);

}
