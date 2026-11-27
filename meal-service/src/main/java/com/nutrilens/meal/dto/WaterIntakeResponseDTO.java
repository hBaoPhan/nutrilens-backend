package com.nutrilens.meal.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WaterIntakeResponseDTO {
    private Long id;
    private Long userId;
    private String username;
    private LocalDate logDate;
    private Integer amountMl;
    private Integer goalMl;
    private Integer percentage;
    private LocalDateTime updatedAt;
}
