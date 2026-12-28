package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.dto.RegisterRequest;
import com.example.documentos.dto.UserDto;
import com.example.documentos.repository.AppUserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@Transactional(readOnly = true)
public class UserService {

    private final AppUserRepository userRepository;
    private final CurrentUser currentUser;
    private final PasswordEncoder passwordEncoder;
    private final MailService mailService;
    private final String frontendUrl;
    private final long verificationTtlHours;
    private final SecureRandom secureRandom = new SecureRandom();

    public UserService(AppUserRepository userRepository,
                       CurrentUser currentUser,
                       PasswordEncoder passwordEncoder,
                       MailService mailService,
                       @Value("${app.frontend-url}") String frontendUrl,
                       @Value("${app.email-verification-ttl-hours:24}") long verificationTtlHours) {
        this.userRepository = userRepository;
        this.currentUser = currentUser;
        this.passwordEncoder = passwordEncoder;
        this.mailService = mailService;
        this.frontendUrl = frontendUrl;
        this.verificationTtlHours = verificationTtlHours;
    }

    public UserDto me() {
        UUID id = currentUser.id();
        var user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no encontrado"));
        return toDto(user);
    }

    @Transactional
    public UserDto register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        var existingOpt = userRepository.findByEmailIgnoreCase(email);

        if (existingOpt.isPresent()) {
            AppUser existing = existingOpt.get();
            if (existing.isEmailVerified() || existing.getGoogleSub() != null) {
                throw new IllegalStateException("Ya existe una cuenta con ese correo electrónico");
            }
            existing.setName(request.name().trim());
            existing.setLastName(request.lastName().trim());
            existing.setAge(request.age());
            existing.setPasswordHash(passwordEncoder.encode(request.password()));
            String rawToken = issueVerificationToken(existing);
            AppUser saved = userRepository.save(existing);
            sendVerificationEmail(saved.getEmail(), rawToken);
            return toDto(saved);
        }

        AppUser user = AppUser.builder()
                .email(email)
                .name(request.name().trim())
                .lastName(request.lastName().trim())
                .age(request.age())
                .passwordHash(passwordEncoder.encode(request.password()))
                .emailVerified(false)
                .build();
        String rawToken = issueVerificationToken(user);
        AppUser saved = userRepository.save(user);
        sendVerificationEmail(saved.getEmail(), rawToken);
        return toDto(saved);
    }

    @Transactional
    public void verifyEmail(String token) {
        String cleanToken = token == null ? "" : token.trim();
        AppUser user = userRepository.findByVerificationTokenHash(hashToken(cleanToken))
                .orElseThrow(this::invalidVerificationLink);
        if (user.getVerificationExpiresAt() == null
                || !user.getVerificationExpiresAt().isAfter(Instant.now())) {
            throw invalidVerificationLink();
        }
        user.setEmailVerified(true);
        user.setVerificationTokenHash(null);
        user.setVerificationExpiresAt(null);
        userRepository.save(user);
    }

    @Transactional
    public void resendVerification(String email) {
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        userRepository.findByEmailIgnoreCase(normalized)
                .filter(user -> !user.isEmailVerified() && user.getGoogleSub() == null)
                .ifPresent(user -> {
                    String rawToken = issueVerificationToken(user);
                    userRepository.save(user);
                    try {
                        sendVerificationEmail(user.getEmail(), rawToken);
                    } catch (RuntimeException e) {
                        log.error("No se pudo reenviar el correo de verificación al usuario {}", user.getId(), e);
                    }
                });
    }

    private void sendVerificationEmail(String email, String rawToken) {
        String link = frontendUrl + "/verificar-email?token=" + rawToken;
        mailService.sendVerificationEmail(email, link, verificationTtlHours);
    }

    private String issueVerificationToken(AppUser user) {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        user.setVerificationTokenHash(hashToken(rawToken));
        user.setVerificationExpiresAt(Instant.now().plus(Duration.ofHours(verificationTtlHours)));
        return rawToken;
    }

    private String hashToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo procesar el token", e);
        }
    }

    private ResponseStatusException invalidVerificationLink() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "El enlace de verificación no es válido o ha caducado");
    }

    private UserDto toDto(AppUser user) {
        return new UserDto(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getLastName(),
                user.getAge(),
                user.getPictureUrl()
        );
    }
}
