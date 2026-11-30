package com.nutrilens.meal.service.impl;

import com.nutrilens.common.exception.ForbiddenException;
import com.nutrilens.meal.dto.AppendChatTurnRequestDTO;
import com.nutrilens.meal.dto.ChatConversationHistoryDTO;
import com.nutrilens.meal.entity.ChatConversation;
import com.nutrilens.meal.entity.ChatMessage;
import com.nutrilens.meal.repository.ChatConversationRepository;
import com.nutrilens.meal.repository.ChatMessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatHistoryServiceImplTest {

    @Mock
    private ChatConversationRepository conversationRepository;
    @Mock
    private ChatMessageRepository messageRepository;

    private ChatHistoryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ChatHistoryServiceImpl(conversationRepository, messageRepository);
    }

    @Test
    void appendTurn_createsConversationAndPersistsBothMessages() {
        when(conversationRepository.findByConversationId("conv-1")).thenReturn(Optional.empty());
        when(conversationRepository.save(any(ChatConversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.countByConversationId("conv-1")).thenReturn(2L);

        AppendChatTurnRequestDTO req = AppendChatTurnRequestDTO.builder()
                .conversationId("conv-1")
                .username("baophan")
                .userMessage("Hôm nay nên ăn gì?")
                .assistantMessage("Bạn nên ăn ức gà áp chảo và rau luộc.")
                .modelSource("GOOGLE_GEMINI")
                .summary("")
                .build();

        ChatConversationHistoryDTO resp = service.appendTurn(req);

        assertEquals("conv-1", resp.getConversationId());
        assertEquals("baophan", resp.getOwner());
        assertEquals(2L, resp.getTotalMessages());
        assertEquals(2, resp.getMessages().size());
        verify(messageRepository).saveAll(any());
    }

    @Test
    void appendTurn_whenConversationOwnedByAnotherUser_throwsForbidden() {
        ChatConversation existing = ChatConversation.builder()
                .conversationId("conv-owned")
                .username("alice")
                .build();
        when(conversationRepository.findByConversationId("conv-owned")).thenReturn(Optional.of(existing));

        AppendChatTurnRequestDTO req = AppendChatTurnRequestDTO.builder()
                .conversationId("conv-owned")
                .username("bob")
                .userMessage("Hi")
                .assistantMessage("Hello")
                .build();

        assertThrows(ForbiddenException.class, () -> service.appendTurn(req));
        verify(messageRepository, never()).saveAll(any());
    }

    @Test
    void getConversationHistory_returnsChronologicalMessagesAndEnforcesAntiIdor() {
        ChatConversation conv = ChatConversation.builder()
                .conversationId("conv-2")
                .username("baophan")
                .summary("summary text")
                .build();
        ChatMessage m2 = ChatMessage.builder()
                .id(2L).conversationId("conv-2").role("assistant").content("Reply")
                .createdAt(LocalDateTime.of(2026, 11, 30, 12, 1))
                .build();
        ChatMessage m1 = ChatMessage.builder()
                .id(1L).conversationId("conv-2").role("user").content("Question")
                .createdAt(LocalDateTime.of(2026, 11, 30, 12, 0))
                .build();

        when(conversationRepository.findByConversationId("conv-2")).thenReturn(Optional.of(conv));
        when(messageRepository.findByConversationIdOrderByIdDesc(eq("conv-2"), any(Pageable.class)))
                .thenReturn(List.of(m2, m1));
        when(messageRepository.countByConversationId("conv-2")).thenReturn(2L);

        ChatConversationHistoryDTO history = service.getConversationHistory("conv-2", "baophan", "ROLE_USER", 30);
        assertEquals(2, history.getMessages().size());
        assertEquals("user", history.getMessages().get(0).getRole());
        assertEquals("assistant", history.getMessages().get(1).getRole());

        assertThrows(ForbiddenException.class,
                () -> service.getConversationHistory("conv-2", "intruder", "ROLE_USER", 30));
    }

    @Test
    void deleteConversation_deletesOwnedConversation() {
        ChatConversation conv = ChatConversation.builder()
                .conversationId("conv-del")
                .username("baophan")
                .build();
        when(conversationRepository.findByConversationId("conv-del")).thenReturn(Optional.of(conv));

        service.deleteConversation("conv-del", "baophan", "ROLE_USER");

        verify(conversationRepository).delete(conv);
    }
}
