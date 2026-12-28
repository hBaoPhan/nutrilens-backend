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
public class NotificationInboxResponseDTO {
    private long unreadCount;
    private List<UserNotificationResponseDTO> items;
}
