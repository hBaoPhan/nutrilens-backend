package com.nutrilens.auth.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateUserStatusRequestDTO {

    @NotNull(message = "isActive flag is required")
    private Boolean isActive;

    @Size(max = 255, message = "Reason must not exceed 255 characters")
    private String reason;
}
