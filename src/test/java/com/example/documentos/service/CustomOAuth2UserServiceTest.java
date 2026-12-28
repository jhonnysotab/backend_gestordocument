package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomOAuth2UserServiceTest {

    @Mock private AppUserRepository userRepository;
    @Mock private OAuth2UserRequest request;

    @Test
    void createsNewVerifiedGoogleUser() {
        OAuth2User google = googleUser("google-sub-new", "Nuevo@Example.com", true);
        CustomOAuth2UserService service = serviceReturning(google);
        when(userRepository.findByGoogleSub("google-sub-new")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("nuevo@example.com")).thenReturn(Optional.empty());
        stubSaveAssignsId();

        OAuth2User result = service.loadUser(request);

        verify(userRepository).save(argThat(user ->
                "google-sub-new".equals(user.getGoogleSub())
                        && "nuevo@example.com".equals(user.getEmail())
                        && user.isEmailVerified()
                        && user.getPasswordHash() == null));
        assertNotNull(result.getAttribute("userId"));
    }

    @Test
    void linksVerifiedLocalAccountAndKeepsItsPassword() {
        AppUser local = AppUser.builder()
                .id(UUID.randomUUID()).email("ana@example.com").name("Ana Local")
                .passwordHash("$2a$local-hash").emailVerified(true).build();
        CustomOAuth2UserService service = serviceReturning(googleUser("google-sub-ana", "ana@example.com", true));
        when(userRepository.findByGoogleSub("google-sub-ana")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("ana@example.com")).thenReturn(Optional.of(local));
        stubSaveAssignsId();

        OAuth2User result = service.loadUser(request);

        assertEquals("google-sub-ana", local.getGoogleSub());
        assertEquals("$2a$local-hash", local.getPasswordHash());
        assertEquals("Ana Local", local.getName());
        assertTrue(local.isEmailVerified());
        assertEquals(local.getId().toString(), result.getAttribute("userId"));
    }

    @Test
    void linksUnverifiedLocalAccountAndClearsUntrustedPassword() {
        AppUser local = AppUser.builder()
                .id(UUID.randomUUID()).email("ana@example.com").name("Ana")
                .passwordHash("$2a$attacker-password").emailVerified(false)
                .verificationTokenHash("pending-token-hash").build();
        CustomOAuth2UserService service = serviceReturning(googleUser("google-sub-ana", "ana@example.com", true));
        when(userRepository.findByGoogleSub("google-sub-ana")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("ana@example.com")).thenReturn(Optional.of(local));
        stubSaveAssignsId();

        service.loadUser(request);

        assertEquals("google-sub-ana", local.getGoogleSub());
        assertNull(local.getPasswordHash());
        assertTrue(local.isEmailVerified());
        assertNull(local.getVerificationTokenHash());
    }

    @Test
    void updatesExistingGoogleAccountWithoutDuplicating() {
        AppUser googleLinked = AppUser.builder()
                .id(UUID.randomUUID()).email("ana@example.com").googleSub("google-sub-ana")
                .emailVerified(true).build();
        CustomOAuth2UserService service = serviceReturning(googleUser("google-sub-ana", "ana@example.com", true));
        when(userRepository.findByGoogleSub("google-sub-ana")).thenReturn(Optional.of(googleLinked));
        when(userRepository.findByEmailIgnoreCase("ana@example.com")).thenReturn(Optional.of(googleLinked));
        when(userRepository.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

        OAuth2User result = service.loadUser(request);

        assertEquals(googleLinked.getId().toString(), result.getAttribute("userId"));
        assertEquals("google-sub-ana", googleLinked.getGoogleSub());
        verify(userRepository).save(googleLinked);
    }

    @Test
    void rejectsGoogleUpdateWhenNewEmailAlreadyBelongsToAnotherAccount() {
        AppUser googleLinked = AppUser.builder()
                .id(UUID.randomUUID()).email("anterior@example.com").googleSub("google-sub-ana")
                .emailVerified(true).build();
        AppUser otherOwner = AppUser.builder()
                .id(UUID.randomUUID()).email("ocupado@example.com").build();
        CustomOAuth2UserService service = serviceReturning(googleUser("google-sub-ana", "ocupado@example.com", true));
        when(userRepository.findByGoogleSub("google-sub-ana")).thenReturn(Optional.of(googleLinked));
        when(userRepository.findByEmailIgnoreCase("ocupado@example.com")).thenReturn(Optional.of(otherOwner));

        assertThrows(OAuth2AuthenticationException.class, () -> service.loadUser(request));
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectsUnverifiedGoogleEmailClaim() {
        CustomOAuth2UserService service = serviceReturning(googleUser("google-sub-x", "x@example.com", false));

        assertThrows(OAuth2AuthenticationException.class, () -> service.loadUser(request));
        verify(userRepository, never()).save(any());
    }

    @Test
    void convertsDataIntegrityViolationIntoOAuth2AuthenticationError() {
        CustomOAuth2UserService service = serviceReturning(googleUser("google-sub-z", "z@example.com", true));
        when(userRepository.findByGoogleSub("google-sub-z")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("z@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(AppUser.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        assertThrows(OAuth2AuthenticationException.class, () -> service.loadUser(request));
    }

    private CustomOAuth2UserService serviceReturning(OAuth2User googleUser) {
        return new CustomOAuth2UserService(userRepository) {
            @Override
            protected OAuth2User loadGoogleUser(OAuth2UserRequest userRequest) {
                return googleUser;
            }
        };
    }

    private void stubSaveAssignsId() {
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            if (user.getId() == null) {
                user.setId(UUID.randomUUID());
            }
            return user;
        });
    }

    private OAuth2User googleUser(String sub, String email, boolean emailVerified) {
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("sub", sub);
        attributes.put("email", email);
        attributes.put("email_verified", emailVerified);
        attributes.put("name", "Nombre Google");
        attributes.put("picture", "https://example.com/pic.png");
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_USER")), attributes, "sub");
    }
}
