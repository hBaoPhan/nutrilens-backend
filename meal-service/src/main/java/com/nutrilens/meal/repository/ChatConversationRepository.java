package com.nutrilens.meal.repository;

import com.nutrilens.meal.entity.ChatConversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ChatConversationRepository extends JpaRepository<ChatConversation, Long> {

    Optional<ChatConversation> findByConversationId(String conversationId);

    List<ChatConversation> findTop20ByUsernameIgnoreCaseOrderByUpdatedAtDesc(String username);
}
