package com.nutrilens.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateUserRoleRequestDTO {

    @NotBlank(message = "Role is required")
    @Pattern(
            regexp = "^(ROLE_USER|ROLE_NUTRITIONIST|ROLE_ADMIN)$",
            message = "Role must be one of ROLE_USER, ROLE_NUTRITIONIST, ROLE_ADMIN"
    )
    private String role;
}
