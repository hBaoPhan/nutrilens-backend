package com.nutrilens.meal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppendChatTurnRequestDTO {

    @NotBlank(message = "conversationId is required")
    @Size(max = 100)
    private String conversationId;

    @NotBlank(message = "username is required")
    @Size(max = 50)
    private String username;

    @NotBlank(message = "userMessage is required")
    @Size(max = 10000)
    private String userMessage;

    @NotBlank(message = "assistantMessage is required")
    @Size(max = 20000)
    private String assistantMessage;

    @Size(max = 100)
    private String modelSource;

    @Size(max = 4000)
    private String summary;
}
