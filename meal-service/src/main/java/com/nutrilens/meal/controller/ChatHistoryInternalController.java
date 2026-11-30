package com.nutrilens.meal.controller;

import com.nutrilens.common.security.SecurityHeaderUtils;
import com.nutrilens.meal.dto.AppendChatTurnRequestDTO;
import com.nutrilens.meal.dto.ChatConversationHistoryDTO;
import com.nutrilens.meal.service.ChatHistoryService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Internal persistence endpoints invoked exclusively by ai-service (RAG Chatbot)
 * using X-Internal-Token to store and hydrate chat history in nutrilens_meal_db.
 */
@Hidden
@RestController
@RequestMapping("/api/v1/chatbot/internal")
@RequiredArgsConstructor
public class ChatHistoryInternalController {

    private final ChatHistoryService chatHistoryService;

    @Value("${security.internal-token}")
    private String internalServiceToken;

    @PostMapping("/turns")
    public ResponseEntity<ChatConversationHistoryDTO> appendTurn(
            @Valid @RequestBody AppendChatTurnRequestDTO request,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        return ResponseEntity.status(HttpStatus.CREATED).body(chatHistoryService.appendTurn(request));
    }

    @GetMapping("/conversations/{conversationId}")
    public ResponseEntity<ChatConversationHistoryDTO> getConversationHistory(
            @PathVariable String conversationId,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String role,
            @RequestParam(defaultValue = "60") int limit,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        return ResponseEntity.ok(
                chatHistoryService.getConversationHistory(conversationId, username, role, limit)
        );
    }

    @GetMapping("/conversations")
    public ResponseEntity<List<ChatConversationHistoryDTO>> listUserConversations(
            @RequestParam String username,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        return ResponseEntity.ok(chatHistoryService.listUserConversations(username));
    }

    @DeleteMapping("/conversations/{conversationId}")
    public ResponseEntity<Map<String, Object>> deleteConversation(
            @PathVariable String conversationId,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String role,
            @RequestHeader(value = SecurityHeaderUtils.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        SecurityHeaderUtils.assertInternalToken(internalToken, internalServiceToken);
        chatHistoryService.deleteConversation(conversationId, username, role);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Conversation deleted"
        ));
    }
}
