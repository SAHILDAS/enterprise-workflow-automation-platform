package com.sahildas.workflow.workflowservice.repository;

import com.sahildas.workflow.workflowservice.domain.WorkflowVersion;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowVersionStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowVersionRepository extends JpaRepository<WorkflowVersion, UUID> {

    List<WorkflowVersion> findByWorkflowIdOrderByVersionNumberDesc(UUID workflowId);

    @EntityGraph(attributePaths = "steps")
    Optional<WorkflowVersion> findByWorkflowIdAndVersionNumber(UUID workflowId, Integer versionNumber);

    Optional<WorkflowVersion> findFirstByWorkflowIdAndStatusOrderByVersionNumberDesc(
            UUID workflowId, WorkflowVersionStatus status);

    List<WorkflowVersion> findByWorkflowIdAndStatus(UUID workflowId, WorkflowVersionStatus status);

    boolean existsByWorkflowIdAndStatus(UUID workflowId, WorkflowVersionStatus status);

    @Query("select coalesce(max(v.versionNumber), 0) from WorkflowVersion v where v.workflow.id = :workflowId")
    int maxVersionNumber(@Param("workflowId") UUID workflowId);

    @Query("select v.workflow.id as workflowId, count(v) as total from WorkflowVersion v "
            + "where v.workflow.id in :ids group by v.workflow.id")
    List<VersionCount> countByWorkflowIds(@Param("ids") List<UUID> ids);

    interface VersionCount {
        UUID getWorkflowId();

        long getTotal();
    }
}
