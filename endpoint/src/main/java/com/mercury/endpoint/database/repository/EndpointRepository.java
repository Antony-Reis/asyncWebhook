package com.mercury.endpoint.database.repository;

import com.mercury.endpoint.database.model.EndpointEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EndpointRepository extends JpaRepository<EndpointEntity, Long> {

    Page<EndpointEntity> findByActiveTrue(Pageable pageable);

    Page<EndpointEntity> findByActiveFalse(Pageable pageable);

    Page<EndpointEntity> findByActive(Boolean active, Pageable pageable);

    boolean existsByUrl(String url);

    boolean existsByUrlAndIdNot(String url, Long id);

    @Query(value = "SELECT e.url FROM endpoints e WHERE e.active = true AND :event = ANY(e.subscribed_events)", nativeQuery = true)
    List<String> findUrlsBySubscribedEvent(@Param("event") String event);
}
