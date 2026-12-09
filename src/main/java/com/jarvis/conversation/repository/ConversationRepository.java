package com.jarvis.conversation.repository;

import com.jarvis.conversation.model.Conversation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence operations for chat conversations.
 */
public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    Page<Conversation> findAllByOrderByUpdatedAtDesc(Pageable pageable);
}
