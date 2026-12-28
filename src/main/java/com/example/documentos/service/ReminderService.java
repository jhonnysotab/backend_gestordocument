package com.example.documentos.service;

import com.example.documentos.domain.Appointment;
import com.example.documentos.repository.AppointmentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Slf4j
@Service
public class ReminderService {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault());

    private final AppointmentRepository appointmentRepository;
    private final MailService mailService;

    public ReminderService(AppointmentRepository appointmentRepository, MailService mailService) {
        this.appointmentRepository = appointmentRepository;
        this.mailService = mailService;
    }

    @Scheduled(fixedDelayString = "${app.reminder.check-interval-ms}")
    @Transactional
    public void sendDueReminders() {
        Instant now = Instant.now();
        List<Appointment> candidates = appointmentRepository.findReminderCandidates(
                now.minus(1, ChronoUnit.DAYS), now.plus(8, ChronoUnit.DAYS));

        for (Appointment appointment : candidates) {
            Instant remindAt = appointment.getStartAt()
                    .minusSeconds(appointment.getReminderMinutes() * 60L);
            if (remindAt.isAfter(now)) {
                continue;
            }
            try {
                mailService.sendReminder(
                        appointment.getUser().getEmail(),
                        "Recordatorio: " + appointment.getTitle(),
                        "Tienes una cita el " + DATE_FORMAT.format(appointment.getStartAt())
                                + (appointment.getLocation() == null ? "" : " en " + appointment.getLocation())
                                + ".\n\nRevisa el checklist de documentos en la aplicación.");
                appointment.setReminderSentAt(now);
            } catch (RuntimeException e) {
                log.error("No se pudo enviar el recordatorio de la cita {}", appointment.getId(), e);
            }
        }
    }
}
