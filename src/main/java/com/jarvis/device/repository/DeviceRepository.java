package com.jarvis.device.repository;

import com.jarvis.device.model.Device;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence operations for registered Jarvis client devices.
 */
public interface DeviceRepository extends JpaRepository<Device, Long> {

    Optional<Device> findByDeviceUid(String deviceUid);

    List<Device> findAllByOrderByLastSeenAtDesc();
}
