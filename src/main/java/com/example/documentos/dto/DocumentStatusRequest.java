package com.example.documentos.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record DocumentStatusRequest(
        @NotBlank @Pattern(regexp = "DISPONIBLE|EN_REVISION|ARCHIVADO") String status
) {
}
