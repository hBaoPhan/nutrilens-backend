package com.nutrilens.meal.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatConversationHistoryDTO {
    private String conversationId;
    private String owner;
    private String summary;
    private long totalMessages;
    private List<ChatMessageDTO> messages;
}
