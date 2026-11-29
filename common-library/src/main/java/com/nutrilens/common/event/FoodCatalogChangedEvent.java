package com.nutrilens.common.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FoodCatalogChangedEvent {

    @Builder.Default
    private String eventId = UUID.randomUUID().toString();

    @Builder.Default
    private int schemaVersion = 1;

    @Builder.Default
    private Instant occurredAt = Instant.now();

    private Long foodId;
    private String foodCode;
    private String displayName;
    private String action; // CREATED, UPDATED, DELETED
}
