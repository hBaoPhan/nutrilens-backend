package com.nutrilens.meal.service.impl;

import com.nutrilens.common.exception.ForbiddenException;
import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.dto.AppendChatTurnRequestDTO;
import com.nutrilens.meal.dto.ChatConversationHistoryDTO;
import com.nutrilens.meal.dto.ChatMessageDTO;
import com.nutrilens.meal.entity.ChatConversation;
import com.nutrilens.meal.entity.ChatMessage;
import com.nutrilens.meal.repository.ChatConversationRepository;
import com.nutrilens.meal.repository.ChatMessageRepository;
import com.nutrilens.meal.service.ChatHistoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChatHistoryServiceImpl implements ChatHistoryService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;

    @Override
    @Transactional
    public ChatConversationHistoryDTO appendTurn(AppendChatTurnRequestDTO request) {
        String convId = request.getConversationId().trim();
        String username = request.getUsername().trim();
        LocalDateTime now = LocalDateTime.now(VN_ZONE);

        ChatConversation conversation = conversationRepository.findByConversationId(convId)
                .map(existing -> {
                    if (!existing.getUsername().equalsIgnoreCase(username)) {
                        throw new ForbiddenException("Forbidden: Conversation belongs to another user");
                    }
                    if (request.getSummary() != null) {
                        existing.setSummary(request.getSummary());
                    }
                    existing.setUpdatedAt(now);
                    return conversationRepository.save(existing);
                })
                .orElseGet(() -> conversationRepository.save(ChatConversation.builder()
                        .conversationId(convId)
                        .username(username)
                        .summary(request.getSummary() != null ? request.getSummary() : "")
                        .createdAt(now)
                        .updatedAt(now)
                        .build()));

        ChatMessage userMsg = ChatMessage.builder()
                .conversationId(convId)
                .role("user")
                .content(request.getUserMessage())
                .createdAt(now)
                .build();

        ChatMessage assistantMsg = ChatMessage.builder()
                .conversationId(convId)
                .role("assistant")
                .content(request.getAssistantMessage())
                .modelSource(request.getModelSource())
                .createdAt(now.plusNanos(1_000_000L))
                .build();

        messageRepository.saveAll(List.of(userMsg, assistantMsg));
        long total = messageRepository.countByConversationId(convId);

        log.debug("[CHAT HISTORY] Persisted turn to MySQL for conv={} user='{}' (totalMsgs={})",
                convId, username, total);

        return ChatConversationHistoryDTO.builder()
                .conversationId(conversation.getConversationId())
                .owner(conversation.getUsername())
                .summary(conversation.getSummary() != null ? conversation.getSummary() : "")
                .totalMessages(total)
                .messages(List.of(toDto(userMsg), toDto(assistantMsg)))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public ChatConversationHistoryDTO getConversationHistory(
            String conversationId,
            String requesterUsername,
            String requesterRole,
            int limit) {
        String convId = conversationId.trim();
        int safeLimit = Math.min(100, Math.max(1, limit));

        Optional<ChatConversation> optConv = conversationRepository.findByConversationId(convId);
        if (optConv.isEmpty()) {
            return ChatConversationHistoryDTO.builder()
                    .conversationId(convId)
                    .owner(null)
                    .summary("")
                    .totalMessages(0)
                    .messages(Collections.emptyList())
                    .build();
        }

        ChatConversation conv = optConv.get();
        if (requesterUsername != null && !requesterUsername.isBlank()) {
            SecurityHeaderUtils.assertOwnerOrAdmin(conv.getUsername(), requesterUsername, requesterRole);
        }

        List<ChatMessage> desc = new ArrayList<>(
                messageRepository.findByConversationIdOrderByIdDesc(convId, PageRequest.of(0, safeLimit))
        );
        Collections.reverse(desc);
        long total = messageRepository.countByConversationId(convId);

        return ChatConversationHistoryDTO.builder()
                .conversationId(conv.getConversationId())
                .owner(conv.getUsername())
                .summary(conv.getSummary() != null ? conv.getSummary() : "")
                .totalMessages(total)
                .messages(desc.stream().map(this::toDto).collect(Collectors.toList()))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatConversationHistoryDTO> listUserConversations(String username) {
        String cleanUser = username.trim();
        return conversationRepository.findTop20ByUsernameIgnoreCaseOrderByUpdatedAtDesc(cleanUser)
                .stream()
                .map(conv -> ChatConversationHistoryDTO.builder()
                        .conversationId(conv.getConversationId())
                        .owner(conv.getUsername())
                        .summary(conv.getSummary() != null ? conv.getSummary() : "")
                        .totalMessages(messageRepository.countByConversationId(conv.getConversationId()))
                        .messages(Collections.emptyList())
                        .build())
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void deleteConversation(String conversationId, String requesterUsername, String requesterRole) {
        String convId = conversationId.trim();
        Optional<ChatConversation> optConv = conversationRepository.findByConversationId(convId);
        if (optConv.isEmpty()) {
            return;
        }
        ChatConversation conv = optConv.get();
        if (requesterUsername != null && !requesterUsername.isBlank()) {
            SecurityHeaderUtils.assertOwnerOrAdmin(conv.getUsername(), requesterUsername, requesterRole);
        }
        conversationRepository.delete(conv);
        log.info("[CHAT HISTORY] Deleted persisted conversation {} (owner={})", convId, conv.getUsername());
    }

    private ChatMessageDTO toDto(ChatMessage entity) {
        return ChatMessageDTO.builder()
                .id(entity.getId())
                .role(entity.getRole())
                .content(entity.getContent())
                .modelSource(entity.getModelSource())
                .timestamp(entity.getCreatedAt() != null ? entity.getCreatedAt().format(ISO_FORMATTER) : "")
                .build();
    }
}
