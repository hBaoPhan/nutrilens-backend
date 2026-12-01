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
public class LoginAuditLogResponseDTO {
    private Long id;
    private Long userId;
    private String username;
    private String eventType;
    private String ipAddress;
    private String deviceName;
    private String platform;
    private String userAgent;
    private String failureReason;
    private LocalDateTime loggedAt;
}
