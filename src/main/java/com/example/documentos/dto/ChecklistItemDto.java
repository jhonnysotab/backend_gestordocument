package com.example.documentos.dto;

import java.util.UUID;

public record ChecklistItemDto(
        UUID id,
        UUID documentId,
        String documentTitle,
        String label,
        boolean done,
        int sortOrder
) {
}
