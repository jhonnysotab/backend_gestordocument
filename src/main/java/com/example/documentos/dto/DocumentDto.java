package com.example.documentos.dto;

import java.time.Instant;
import java.util.UUID;

public record DocumentDto(
        UUID id,
        UUID categoryId,
        String title,
        String description,
        String originalFilename,
        String contentType,
        long sizeBytes,
        String status,
        Instant uploadedAt
) {
}
