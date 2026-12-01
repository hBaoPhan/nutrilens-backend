package com.nutrilens.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActiveSessionResponseDTO {
    private Long sessionId;
    private Long userId;
    private String username;
    private String ipAddress;
    private String deviceName;
    private String platform;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
}
