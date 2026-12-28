package com.example.documentos.dto;

import java.util.List;
import java.util.UUID;

public record FolderContentsDto(
        UUID id,
        String name,
        int subfolderCount,
        List<DocumentDto> documents
) {
}
