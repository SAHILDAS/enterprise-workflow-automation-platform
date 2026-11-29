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

    @Modifying
    @Query(value = """
            UPDATE workflows
               SET run_count = run_count + 1,
                   last_run_at = :at,
                   last_run_status = 'RUNNING'
             WHERE id = :id
            """, nativeQuery = true)
    int recordRunStarted(@Param("id") UUID id, @Param("at") Instant at);

    @Modifying
    @Query(value = """
            UPDATE workflows
               SET last_run_status = :status,
                   failure_count = failure_count + :failed
             WHERE id = :id
            """, nativeQuery = true)
    int recordRunFinished(@Param("id") UUID id, @Param("status") String status, @Param("failed") int failed);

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
