package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.dto.RegisterRequest;
import com.example.documentos.dto.UserDto;
import com.example.documentos.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock private AppUserRepository userRepository;
    @Mock private CurrentUser currentUser;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private MailService mailService;

    private UserService service() {
        return new UserService(userRepository, currentUser, passwordEncoder, mailService, "http://localhost:4200", 24L);
    }

    @Test
    void registersLocalUserUnverifiedAndSendsVerificationEmail() throws Exception {
        when(userRepository.findByEmailIgnoreCase("juan@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("claveSegura123")).thenReturn("$2a$hash");
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            user.setId(UUID.randomUUID());
            return user;
        });

        RegisterRequest request = new RegisterRequest(
                "Juan", "Pérez", "Juan@Example.com", 34, "claveSegura123", "claveSegura123");
        UserDto result = service().register(request);

        assertEquals("juan@example.com", result.email());
        assertEquals("Juan", result.name());
        assertEquals("Pérez", result.lastName());
        assertEquals(34, result.age());

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendVerificationEmail(eq("juan@example.com"), linkCaptor.capture(), eq(24L));
        String link = linkCaptor.getValue();
        assertTrue(link.startsWith("http://localhost:4200/verificar-email?token="));
        String rawToken = link.substring(link.indexOf("token=") + 6);

        verify(userRepository).save(argThat(user ->
                "$2a$hash".equals(user.getPasswordHash())
                        && user.getGoogleSub() == null
                        && !user.isEmailVerified()
                        && sha256(rawToken).equals(user.getVerificationTokenHash())));
    }

    @Test
    void rejectsDuplicatedVerifiedEmail() {
        AppUser existing = AppUser.builder().email("juan@example.com").emailVerified(true).build();
        when(userRepository.findByEmailIgnoreCase("juan@example.com")).thenReturn(Optional.of(existing));

        RegisterRequest request = new RegisterRequest(
                "Juan", "Pérez", "juan@example.com", 34, "claveSegura123", "claveSegura123");

        assertThrows(IllegalStateException.class, () -> service().register(request));
        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder, mailService);
    }

    @Test
    void rejectsDuplicatedGoogleLinkedEmailEvenIfLocalFlagUnverified() {
        AppUser existing = AppUser.builder()
                .email("juan@example.com").emailVerified(false).googleSub("google-sub-1").build();
        when(userRepository.findByEmailIgnoreCase("juan@example.com")).thenReturn(Optional.of(existing));

        RegisterRequest request = new RegisterRequest(
                "Juan", "Pérez", "juan@example.com", 34, "claveSegura123", "claveSegura123");

        assertThrows(IllegalStateException.class, () -> service().register(request));
        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder, mailService);
    }

    @Test
    void allowsOverwritingUnverifiedLocalAccountToPreventEmailSquatting() {
        AppUser existing = AppUser.builder()
                .email("juan@example.com").emailVerified(false).passwordHash("old-hash").build();
        when(userRepository.findByEmailIgnoreCase("juan@example.com")).thenReturn(Optional.of(existing));
        when(passwordEncoder.encode("NuevaClave123")).thenReturn("new-hash");
        when(userRepository.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

        service().register(new RegisterRequest(
                "Juan", "Pérez", "juan@example.com", 34, "NuevaClave123", "NuevaClave123"));

        assertEquals("new-hash", existing.getPasswordHash());
        assertNotNull(existing.getVerificationTokenHash());
        verify(mailService).sendVerificationEmail(eq("juan@example.com"), anyString(), eq(24L));
    }

    @Test
    void verifyEmailMarksAccountVerifiedAndConsumesToken() {
        String rawToken = "token-super-secreto";
        AppUser user = AppUser.builder()
                .email("ana@example.com")
                .emailVerified(false)
                .verificationTokenHash(sha256(rawToken))
                .verificationExpiresAt(Instant.now().plusSeconds(3600))
                .build();
        when(userRepository.findByVerificationTokenHash(sha256(rawToken))).thenReturn(Optional.of(user));

        service().verifyEmail(rawToken);

        assertTrue(user.isEmailVerified());
        assertNull(user.getVerificationTokenHash());
        assertNull(user.getVerificationExpiresAt());
        verify(userRepository).save(user);
    }

    @Test
    void verifyEmailRejectsExpiredOrUnknownTokens() {
        AppUser expired = AppUser.builder()
                .emailVerified(false)
                .verificationExpiresAt(Instant.now().minusSeconds(10))
                .build();
        when(userRepository.findByVerificationTokenHash(anyString())).thenReturn(Optional.of(expired));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service().verifyEmail("cualquiera"));
        assertEquals(400, error.getStatusCode().value());
        assertFalse(expired.isEmailVerified());
        verify(userRepository, never()).save(any());
    }

    @Test
    void resendVerificationSwallowsMailErrorsAndOnlyTargetsUnverifiedLocalAccounts() {
        AppUser pending = AppUser.builder().id(UUID.randomUUID())
                .email("pendiente@example.com").emailVerified(false).build();
        when(userRepository.findByEmailIgnoreCase("pendiente@example.com")).thenReturn(Optional.of(pending));
        doThrow(new MailSendException("SMTP caído")).when(mailService)
                .sendVerificationEmail(eq("pendiente@example.com"), anyString(), eq(24L));

        assertDoesNotThrow(() -> service().resendVerification("Pendiente@example.com"));

        AppUser verified = AppUser.builder().email("ok@example.com").emailVerified(true).build();
        when(userRepository.findByEmailIgnoreCase("ok@example.com")).thenReturn(Optional.of(verified));
        service().resendVerification("ok@example.com");

        verify(mailService, times(1)).sendVerificationEmail(eq("pendiente@example.com"), anyString(), eq(24L));
        verify(userRepository, times(1)).save(pending);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
