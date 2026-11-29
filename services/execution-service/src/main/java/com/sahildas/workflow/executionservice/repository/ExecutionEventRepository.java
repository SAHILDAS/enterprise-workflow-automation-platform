package com.sahildas.workflow.executionservice.repository;

import com.sahildas.workflow.executionservice.domain.ExecutionEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExecutionEventRepository extends JpaRepository<ExecutionEvent, UUID> {

    List<ExecutionEvent> findByExecutionIdOrderByOccurredAtAsc(UUID executionId);
}
