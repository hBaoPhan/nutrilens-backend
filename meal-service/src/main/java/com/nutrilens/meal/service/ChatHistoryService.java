package com.nutrilens.meal.service;

import com.nutrilens.meal.dto.AppendChatTurnRequestDTO;
import com.nutrilens.meal.dto.ChatConversationHistoryDTO;

import java.util.List;

public interface ChatHistoryService {

    ChatConversationHistoryDTO appendTurn(AppendChatTurnRequestDTO request);

    ChatConversationHistoryDTO getConversationHistory(
            String conversationId,
            String requesterUsername,
            String requesterRole,
            int limit);

    List<ChatConversationHistoryDTO> listUserConversations(String username);

    void deleteConversation(String conversationId, String requesterUsername, String requesterRole);
}
