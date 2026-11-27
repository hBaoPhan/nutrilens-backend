package com.nutrilens.meal.service.impl;

import com.nutrilens.common.exception.BadRequestException;
import com.nutrilens.meal.dto.AddWaterIntakeRequestDTO;
import com.nutrilens.meal.dto.WaterIntakeResponseDTO;
import com.nutrilens.meal.entity.DailyWaterIntake;
import com.nutrilens.meal.repository.DailyWaterIntakeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WaterIntakeServiceImplTest {

    @Mock
    private DailyWaterIntakeRepository repository;

    @InjectMocks
    private WaterIntakeServiceImpl service;

    @Test
    void addWaterIntake_executesAtomicUpsertAndComputesPercentage() {
        LocalDate targetDate = LocalDate.of(2026, 11, 27);
        when(repository.findByUsernameIgnoreCaseAndLogDate("baophan", targetDate))
                .thenReturn(Optional.of(DailyWaterIntake.builder()
                        .id(5L)
                        .userId(2L)
                        .username("baophan")
                        .logDate(targetDate)
                        .amountMl(1150)
                        .goalMl(2300)
                        .build()));

        AddWaterIntakeRequestDTO req = AddWaterIntakeRequestDTO.builder()
                .deltaMl(500)
                .goalMl(2300)
                .logDate("2026-11-27")
                .build();

        WaterIntakeResponseDTO result = service.addWaterIntake(2L, "baophan", req);

        verify(repository).upsertAtomicDelta(2L, "baophan", targetDate, 500, 2300, 1);
        assertEquals(1150, result.getAmountMl());
        assertEquals(2300, result.getGoalMl());
        assertEquals(50, result.getPercentage());
    }

    @Test
    void addWaterIntake_rejectsInvalidDateFormat() {
        AddWaterIntakeRequestDTO req = AddWaterIntakeRequestDTO.builder()
                .deltaMl(250)
                .logDate("27-11-2026")
                .build();
        assertThrows(BadRequestException.class, () -> service.addWaterIntake(2L, "baophan", req));
    }

    @Test
    void getTodayWaterIntake_returnsZeroWhenNoRecordExists() {
        when(repository.findByUsernameIgnoreCaseAndLogDate(eq("baophan"), any(LocalDate.class)))
                .thenReturn(Optional.empty());

        WaterIntakeResponseDTO result = service.getTodayWaterIntake("baophan", 2400);

        assertEquals(0, result.getAmountMl());
        assertEquals(2400, result.getGoalMl());
        assertEquals(0, result.getPercentage());
    }
}
