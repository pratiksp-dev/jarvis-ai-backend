package com.jarvis.integration.desktop.repository;

import com.jarvis.integration.desktop.model.AgentPairing;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentPairingRepository extends JpaRepository<AgentPairing, Long> {

    Optional<AgentPairing> findByPairingId(String pairingId);

    List<AgentPairing> findByDeviceDeviceUidOrderByCreatedAtDesc(String deviceUid);

    List<AgentPairing> findByOwnerKeyOrderByCreatedAtDesc(String ownerKey);

    List<AgentPairing> findByRevokedFalseOrderByLastHeartbeatAtDesc();

    List<AgentPairing> findAllByOrderByCreatedAtDesc();
}
