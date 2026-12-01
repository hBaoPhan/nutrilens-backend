package com.nutrilens.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientRequestMetadata {
    @Builder.Default
    private String ipAddress = "unknown";
    @Builder.Default
    private String deviceName = "Unknown Device";
    @Builder.Default
    private String platform = "UNKNOWN";
    @Builder.Default
    private String userAgent = "";

    public static ClientRequestMetadata unknown() {
        return ClientRequestMetadata.builder().build();
    }
}
