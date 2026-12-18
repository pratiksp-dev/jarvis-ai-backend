package com.jarvis.device.repository;

import com.jarvis.device.model.DeviceSession;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence operations for revocable device sessions.
 */
public interface DeviceSessionRepository extends JpaRepository<DeviceSession, Long> {

    Optional<DeviceSession> findByTokenId(String tokenId);

    List<DeviceSession> findAllByOrderByCreatedAtDesc();
}
