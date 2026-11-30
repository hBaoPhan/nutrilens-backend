package com.nutrilens.meal.repository;

import com.nutrilens.meal.entity.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByConversationIdOrderByIdDesc(String conversationId, Pageable pageable);

    long countByConversationId(String conversationId);
}
