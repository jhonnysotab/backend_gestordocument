package com.example.documentos.dto;

import java.util.UUID;

public record CategoryDto(UUID id, UUID parentId, String name, String color, String icon, String description) {
}
