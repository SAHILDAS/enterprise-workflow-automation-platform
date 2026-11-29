package com.sahildas.workflow.executionservice.repository;

import com.sahildas.workflow.executionservice.domain.StepExecution;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StepExecutionRepository extends JpaRepository<StepExecution, UUID> {

    /**
     * The engine's work queue: due steps, oldest first. SKIP LOCKED lets many workers poll the
     * same table without blocking each other or claiming the same step twice. Steps of legacy
     * executions (no definition snapshot) are never picked up.
     */
    @Query(value = """
            SELECT s.* FROM step_executions s
              JOIN workflow_executions e ON e.id = s.workflow_execution_id
             WHERE s.status IN ('SCHEDULED', 'RETRY_SCHEDULED', 'WAITING', 'WAITING_APPROVAL')
               AND s.next_run_at <= :now
               AND e.definition_snapshot IS NOT NULL
               AND e.status IN ('RUNNING', 'WAITING')
             ORDER BY s.next_run_at
             LIMIT :limit
             FOR UPDATE OF s SKIP LOCKED
            """, nativeQuery = true)
    List<StepExecution> lockDue(@Param("now") Instant now, @Param("limit") int limit);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StepExecution s where s.id = :id")
    Optional<StepExecution> lockById(@Param("id") UUID id);

    @Query("""
            select s from StepExecution s
             where s.status = com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus.RUNNING
               and s.lockedUntil < :now
            """)
    List<StepExecution> findExpiredLeases(@Param("now") Instant now, Limit limit);

    List<StepExecution> findByExecutionIdOrderBySequenceAscCreatedAtAsc(UUID executionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from StepExecution s
             where s.executionId = :executionId and s.stepKey = :stepKey
               and s.status = com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus.WAITING_APPROVAL
            """)
    Optional<StepExecution> lockPendingApproval(@Param("executionId") UUID executionId, @Param("stepKey") String stepKey);

    @Query("select coalesce(max(s.sequence), -1) from StepExecution s where s.executionId = :executionId")
    int maxSequence(@Param("executionId") UUID executionId);

    @Query(value = """
            select s from StepExecution s join fetch s.workflowExecution e
             where s.status = com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus.WAITING_APPROVAL
            """,
            countQuery = """
            select count(s) from StepExecution s
             where s.status = com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus.WAITING_APPROVAL
            """)
    Page<StepExecution> findPendingApprovals(Pageable pageable);

    @Query(value = """
            select s from StepExecution s join fetch s.workflowExecution e
             where s.status = com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus.WAITING_APPROVAL
               and array_contains(s.approvalAssignees, :assignee)
            """,
            countQuery = """
            select count(s) from StepExecution s
             where s.status = com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus.WAITING_APPROVAL
               and array_contains(s.approvalAssignees, :assignee)
            """)
    Page<StepExecution> findPendingApprovalsFor(@Param("assignee") String assignee, Pageable pageable);
}
