package com.example.documentos.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record AppointmentRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 255) String location,
        @Size(max = 2000) String description,
        @NotNull Instant startAt,
        @NotNull Instant endAt,
        Integer reminderMinutes,
        List<UUID> documentIds
) {
    public List<UUID> documentIds() {
        return documentIds == null ? List.of() : documentIds;
    }

    @AssertTrue(message = "endAt debe ser posterior a startAt")
    public boolean isDateRangeValid() {
        return startAt != null && endAt != null && endAt.isAfter(startAt);
    }
}
