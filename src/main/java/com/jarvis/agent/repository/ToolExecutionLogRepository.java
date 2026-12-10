package com.jarvis.agent.repository;

import com.jarvis.agent.model.ToolExecutionLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ToolExecutionLogRepository extends JpaRepository<ToolExecutionLog, Long> {
    List<ToolExecutionLog> findByTaskRunIdOrderByCreatedAtAsc(Long taskRunId);
}
