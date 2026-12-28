package com.example.documentos.repository;

import com.example.documentos.domain.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {
    Optional<AppUser> findByGoogleSub(String googleSub);

    Optional<AppUser> findByEmailIgnoreCase(String email);

    Optional<AppUser> findByVerificationTokenHash(String verificationTokenHash);

    boolean existsByEmailIgnoreCase(String email);
}
