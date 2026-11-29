package com.sahildas.workflow.workflowservice.repository;

import com.sahildas.workflow.workflowservice.domain.Workflow;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowStatus;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface WorkflowRepository extends JpaRepository<Workflow, UUID>, JpaSpecificationExecutor<Workflow> {

    boolean existsByNameIgnoreCase(String name);

    // Events can arrive out of order (SNS/SQS standard queues, consumer retries). The status is
    // only replaced by an event at least as recent as the one that set it (last_status_at).

    @Modifying
    @Query(value = """
            UPDATE workflows
               SET run_count = run_count + 1,
                   last_run_at = GREATEST(COALESCE(last_run_at, :at), :at),
                   last_run_status = CASE WHEN last_status_at IS NULL OR last_status_at <= :at
                                          THEN 'RUNNING' ELSE last_run_status END,
                   last_status_at = GREATEST(COALESCE(last_status_at, :at), :at)
             WHERE id = :id
            """, nativeQuery = true)
    int recordRunStarted(@Param("id") UUID id, @Param("at") Instant at);

    @Modifying
    @Query(value = """
            UPDATE workflows
               SET failure_count = failure_count + :failed,
                   last_run_status = CASE WHEN last_status_at IS NULL OR last_status_at <= :at
                                          THEN :status ELSE last_run_status END,
                   last_status_at = GREATEST(COALESCE(last_status_at, :at), :at)
             WHERE id = :id
            """, nativeQuery = true)
    int recordRunFinished(@Param("id") UUID id, @Param("status") String status, @Param("failed") int failed,
                          @Param("at") Instant at);

    static Specification<Workflow> hasStatus(WorkflowStatus status) {
        return (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
    }

    static Specification<Workflow> nameContains(String text) {
        if (text == null || text.isBlank()) {
            return (root, query, cb) -> null;
        }
        String pattern = "%" + text.trim().toLowerCase()
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return (root, query, cb) -> cb.like(cb.lower(root.get("name")), pattern, '\\');
    }
}
