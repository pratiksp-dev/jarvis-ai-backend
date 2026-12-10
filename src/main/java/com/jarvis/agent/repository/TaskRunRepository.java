package com.jarvis.agent.repository;

import com.jarvis.agent.model.TaskRun;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskRunRepository extends JpaRepository<TaskRun, Long> {
    List<TaskRun> findTop20ByConversationIdOrderByCreatedAtDesc(Long conversationId);
}
