package com.sahildas.workflow.executionservice.repository;

import com.sahildas.workflow.executionservice.domain.WorkflowExecution;
import com.sahildas.workflow.executionservice.domain.enums.ExecutionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowExecutionRepository
        extends JpaRepository<WorkflowExecution, UUID>, JpaSpecificationExecutor<WorkflowExecution> {

    /**
     * Row lock that serialises every state change of one execution (engine, approvals, cancel).
     * Lock order is always execution first, then step.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from WorkflowExecution e where e.id = :id")
    Optional<WorkflowExecution> lockById(@Param("id") UUID id);

    Optional<WorkflowExecution> findByIdempotencyKey(String idempotencyKey);

    @Query("""
            select e.id from WorkflowExecution e
             where e.status in (com.sahildas.workflow.executionservice.domain.enums.ExecutionStatus.RUNNING,
                                com.sahildas.workflow.executionservice.domain.enums.ExecutionStatus.WAITING)
               and e.deadlineAt < :now
            """)
    List<UUID> findPastDeadline(@Param("now") Instant now, org.springframework.data.domain.Limit limit);

    static Specification<WorkflowExecution> forWorkflow(UUID workflowId) {
        return (root, query, cb) -> workflowId == null ? null : cb.equal(root.get("workflowId"), workflowId);
    }

    static Specification<WorkflowExecution> hasStatus(ExecutionStatus status) {
        return (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
    }

    static Specification<WorkflowExecution> initiatedBy(String user) {
        return (root, query, cb) -> user == null || user.isBlank() ? null : cb.equal(root.get("initiatedBy"), user);
    }
}
