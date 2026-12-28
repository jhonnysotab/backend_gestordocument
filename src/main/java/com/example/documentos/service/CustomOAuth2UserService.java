package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.repository.AppUserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Service
public class CustomOAuth2UserService extends DefaultOAuth2UserService {

    private final AppUserRepository userRepository;

    public CustomOAuth2UserService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User googleUser = loadGoogleUser(userRequest);

        String subject = googleUser.getAttribute("sub");
        String rawEmail = googleUser.getAttribute("email");
        String name = googleUser.getAttribute("name");
        String picture = googleUser.getAttribute("picture");
        boolean emailVerified = isGoogleEmailVerified(googleUser);

        if (subject == null || rawEmail == null || rawEmail.isBlank()) {
            throw new OAuth2AuthenticationException("La cuenta de Google no devolvió sub o email");
        }
        if (!emailVerified) {
            throw new OAuth2AuthenticationException("El correo electrónico de Google no está verificado");
        }

        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        AppUser user;
        try {
            user = userRepository.findByGoogleSub(subject)
                    .map(existing -> updateFromGoogle(existing, subject, email, name, picture))
                    .orElseGet(() -> linkOrCreate(subject, email, name, picture));
            user = userRepository.save(user);
            userRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new OAuth2AuthenticationException("No se pudo vincular la cuenta de Google con este correo electrónico");
        }

        Map<String, Object> attributes = new LinkedHashMap<>(googleUser.getAttributes());
        attributes.put("userId", user.getId().toString());
        return new DefaultOAuth2User(googleUser.getAuthorities(), attributes, "sub");
    }

    protected OAuth2User loadGoogleUser(OAuth2UserRequest userRequest) {
        return super.loadUser(userRequest);
    }

    private AppUser linkOrCreate(String subject, String email, String name, String picture) {
        return userRepository.findByEmailIgnoreCase(email)
                .map(existing -> linkExistingAccount(existing, subject, name, picture))
                .orElseGet(() -> AppUser.builder()
                        .googleSub(subject)
                        .email(email)
                        .name(name == null || name.isBlank() ? email : name)
                        .pictureUrl(picture)
                        .emailVerified(true)
                        .build());
    }

    private AppUser linkExistingAccount(AppUser existing, String subject, String name, String picture) {
        boolean wasVerifiedLocally = existing.isEmailVerified();
        existing.setGoogleSub(subject);
        existing.setName(existing.getName() == null || existing.getName().isBlank()
                ? (name == null || name.isBlank() ? existing.getEmail() : name)
                : existing.getName());
        existing.setPictureUrl(picture != null ? picture : existing.getPictureUrl());
        existing.setEmailVerified(true);
        existing.setVerificationTokenHash(null);
        existing.setVerificationExpiresAt(null);
        if (!wasVerifiedLocally) {
            existing.setPasswordHash(null);
        }
        return existing;
    }

    private AppUser updateFromGoogle(AppUser existing, String subject, String email, String name, String picture) {
        userRepository.findByEmailIgnoreCase(email)
                .filter(other -> !other.getId().equals(existing.getId()))
                .ifPresent(other -> {
                    throw new DataIntegrityViolationException("Email ya asociado a otra cuenta");
                });
        existing.setEmail(email);
        existing.setName(name == null || name.isBlank() ? existing.getName() : name);
        existing.setPictureUrl(picture != null ? picture : existing.getPictureUrl());
        existing.setEmailVerified(true);
        existing.setVerificationTokenHash(null);
        existing.setVerificationExpiresAt(null);
        return existing;
    }

    private boolean isGoogleEmailVerified(OAuth2User googleUser) {
        Object claim = googleUser.getAttribute("email_verified");
        if (claim instanceof Boolean value) {
            return value;
        }
        return claim != null && Boolean.parseBoolean(claim.toString());
    }
}
