package com.jarvis.agent.repository;

import com.jarvis.agent.model.ApprovalRequest;
import com.jarvis.agent.model.ApprovalStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, Long> {
    List<ApprovalRequest> findByStatusOrderByCreatedAtDesc(ApprovalStatus status);

    List<ApprovalRequest> findByTaskRunIdOrderByCreatedAtDesc(Long taskRunId);
}
