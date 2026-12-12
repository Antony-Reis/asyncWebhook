package com.mercury.process.database.repository;

import com.mercury.process.database.model.DlqStatus;
import com.mercury.process.database.model.EventProcessDlqEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface EventProcessDlqRepository extends JpaRepository<EventProcessDlqEntity, UUID>, JpaSpecificationExecutor<EventProcessDlqEntity> {

    List<EventProcessDlqEntity> findByProcessId(UUID processId);

    List<EventProcessDlqEntity> findByStatus(DlqStatus status);

    List<EventProcessDlqEntity> findByFailedAtBetween(Instant startDate, Instant endDate);

    @Query("""
            SELECT CASE
                WHEN COUNT(e) > 0
                 AND SUM(CASE WHEN e.status <> com.mercury.process.database.model.DlqStatus.SUCCESS THEN 1 ELSE 0 END) = 0
                THEN true
                ELSE false
            END
            FROM EventProcessDlqEntity e
            WHERE e.processId = :processId
            """)
    boolean areAllSuccessByProcessId(@Param("processId") UUID processId);
}
