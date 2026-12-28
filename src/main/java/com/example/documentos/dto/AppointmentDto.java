package com.example.documentos.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AppointmentDto(
        UUID id,
        String title,
        String location,
        String description,
        Instant startAt,
        Instant endAt,
        Integer reminderMinutes,
        List<UUID> documentIds,
        List<ChecklistItemDto> checklist
) {
}
