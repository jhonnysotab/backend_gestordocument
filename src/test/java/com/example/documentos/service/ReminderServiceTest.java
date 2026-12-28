package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.domain.Appointment;
import com.example.documentos.repository.AppointmentRepository;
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
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReminderServiceTest {

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private MailService mailService;

    private ReminderService service;

    @BeforeEach
    void setUp() {
        service = new ReminderService(appointmentRepository, mailService);
    }

    @Test
    void sendsReminderForDueAppointmentAndMarksItAsSent() {
        Appointment appointment = appointment(UUID.randomUUID(), Instant.now().plus(30, ChronoUnit.MINUTES), 60);
        when(appointmentRepository.findReminderCandidates(any(), any())).thenReturn(List.of(appointment));

        service.sendDueReminders();

        verify(mailService).sendReminder(eq("usuario@example.com"), contains("Recordatorio"), anyString());
        assertNotNull(appointment.getReminderSentAt());
    }

    @Test
    void doesNotSendReminderBeforeThreshold() {
        Appointment appointment = appointment(UUID.randomUUID(), Instant.now().plus(2, ChronoUnit.HOURS), 60);
        when(appointmentRepository.findReminderCandidates(any(), any())).thenReturn(List.of(appointment));

        service.sendDueReminders();

        verifyNoInteractions(mailService);
        assertNull(appointment.getReminderSentAt());
    }

    private Appointment appointment(UUID id, Instant startAt, int reminderMinutes) {
        return Appointment.builder()
                .id(id)
                .user(AppUser.builder().email("usuario@example.com").build())
                .title("Presentar documentos")
                .startAt(startAt)
                .reminderMinutes(reminderMinutes)
                .build();
    }
}
