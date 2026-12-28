package com.example.documentos.dto;

import java.util.UUID;

public record UserDto(
        UUID id,
        String email,
        String name,
        String lastName,
        Integer age,
        String pictureUrl
) {
}
