package com.example.documentos.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CategoryRequest(
        @NotBlank @Size(max = 120) String name,
        UUID parentId,
        @Size(max = 20) String color,
        @Size(max = 50) String icon,
        @Size(max = 500) String description
) {
}
