package com.example.documentos.repository;

import com.example.documentos.domain.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    List<Appointment> findByUserIdAndStartAtBetweenOrderByStartAtAsc(UUID userId, Instant from, Instant to);

    Optional<Appointment> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            select distinct a from Appointment a
            left join fetch a.documents
            where a.reminderSentAt is null and a.startAt between :from and :to
            """)
    List<Appointment> findReminderCandidates(@Param("from") Instant from, @Param("to") Instant to);
}
