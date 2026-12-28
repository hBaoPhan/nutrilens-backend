package com.nutrilens.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OtpRequestResponseDTO {
    @Builder.Default
    private Boolean success = true;
    private String message;
    private String email;
    private int expiresInSeconds;
    private int resendCooldownSeconds;
    @Builder.Default
    private Boolean queued = false;
}
