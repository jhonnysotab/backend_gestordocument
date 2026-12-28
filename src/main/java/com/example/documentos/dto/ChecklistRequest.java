package com.example.documentos.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChecklistRequest(@NotBlank @Size(max = 300) String label) {
}
