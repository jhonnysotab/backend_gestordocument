package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.domain.Appointment;
import com.example.documentos.domain.Document;
import com.example.documentos.dto.AppointmentDto;
import com.example.documentos.dto.AppointmentRequest;
import com.example.documentos.repository.AppUserRepository;
import com.example.documentos.repository.AppointmentRepository;
import com.example.documentos.repository.ChecklistItemRepository;
import com.example.documentos.repository.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private DocumentRepository documentRepository;
    @Mock private ChecklistItemRepository checklistRepository;
    @Mock private AppUserRepository userRepository;
    @Mock private CurrentUser currentUser;

    private AppointmentService service;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AppointmentService(appointmentRepository, documentRepository, checklistRepository,
                userRepository, currentUser);
    }

    @Test
    void createsChecklistItemForEachLinkedDocument() {
        UUID documentId = UUID.randomUUID();
        Document document = Document.builder().id(documentId).title("DNI").build();
        when(currentUser.id()).thenReturn(userId);
        when(documentRepository.findAllByIdInAndUserId(anyList(), eq(userId))).thenReturn(List.of(document));
        when(userRepository.getReferenceById(userId)).thenReturn(AppUser.builder().id(userId).build());
        when(appointmentRepository.save(any(Appointment.class))).thenAnswer(invocation -> {
            Appointment appointment = invocation.getArgument(0);
            appointment.setId(UUID.randomUUID());
            return appointment;
        });

        AppointmentRequest request = new AppointmentRequest(
                "Toma de huella", "Oficina", null,
                Instant.now().plus(1, ChronoUnit.DAYS),
                Instant.now().plus(1, ChronoUnit.DAYS).plusSeconds(1800),
                60, List.of(documentId));

        AppointmentDto result = service.create(request);

        assertEquals(1, result.checklist().size());
        assertEquals("Adjuntar: DNI", result.checklist().get(0).label());
        assertEquals(documentId, result.documentIds().get(0));
        assertFalse(result.checklist().get(0).done());
        verify(appointmentRepository).save(any(Appointment.class));
        verifyNoInteractions(checklistRepository);
    }

    @Test
    void rejectsUnknownDocuments() {
        UUID documentId = UUID.randomUUID();
        when(currentUser.id()).thenReturn(userId);
        when(documentRepository.findAllByIdInAndUserId(anyList(), eq(userId))).thenReturn(List.of());

        AppointmentRequest request = new AppointmentRequest(
                "Cita", null, null, Instant.now(), Instant.now().plusSeconds(600), 30, List.of(documentId));

        assertThrows(IllegalArgumentException.class, () -> service.create(request));
        verify(appointmentRepository, never()).save(any());
    }
}
