package com.jarvis.memory.repository;

import com.jarvis.memory.model.Memory;
import com.jarvis.memory.model.MemoryCategory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemoryRepository extends JpaRepository<Memory, Long> {
    List<Memory> findByOwnerKeyOrderByUpdatedAtDesc(String ownerKey);

    List<Memory> findByOwnerKeyAndCategoryOrderByUpdatedAtDesc(String ownerKey, MemoryCategory category);

    Optional<Memory> findByIdAndOwnerKey(Long id, String ownerKey);
}
