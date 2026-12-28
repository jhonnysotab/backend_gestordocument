package com.example.documentos.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Email @Size(max = 320) String email,
        @NotNull @Min(1) @Max(120) Integer age,
        @NotBlank @Size(min = 8, max = 100) String password,
        @NotBlank @Size(max = 100) String confirmPassword
) {
    @AssertTrue(message = "Las contraseñas no coinciden")
    public boolean isPasswordsMatch() {
        return password != null && password.equals(confirmPassword);
    }
}
