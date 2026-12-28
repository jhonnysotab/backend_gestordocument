package com.example.documentos.repository;

import com.example.documentos.domain.ChecklistItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, UUID> {

    List<ChecklistItem> findByAppointmentIdOrderBySortOrderAsc(UUID appointmentId);

    @Query("select c from ChecklistItem c where c.id = :id and c.appointment.user.id = :userId")
    Optional<ChecklistItem> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);
}
