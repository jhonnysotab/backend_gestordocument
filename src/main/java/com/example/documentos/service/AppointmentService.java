package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.domain.Appointment;
import com.example.documentos.domain.ChecklistItem;
import com.example.documentos.domain.Document;
import com.example.documentos.dto.AppointmentDto;
import com.example.documentos.dto.AppointmentRequest;
import com.example.documentos.dto.ChecklistItemDto;
import com.example.documentos.dto.ChecklistRequest;
import com.example.documentos.dto.ChecklistUpdateRequest;
import com.example.documentos.repository.AppUserRepository;
import com.example.documentos.repository.AppointmentRepository;
import com.example.documentos.repository.ChecklistItemRepository;
import com.example.documentos.repository.DocumentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional
public class AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final DocumentRepository documentRepository;
    private final ChecklistItemRepository checklistRepository;
    private final AppUserRepository userRepository;
    private final CurrentUser currentUser;

    public AppointmentService(AppointmentRepository appointmentRepository,
                              DocumentRepository documentRepository,
                              ChecklistItemRepository checklistRepository,
                              AppUserRepository userRepository,
                              CurrentUser currentUser) {
        this.appointmentRepository = appointmentRepository;
        this.documentRepository = documentRepository;
        this.checklistRepository = checklistRepository;
        this.userRepository = userRepository;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<AppointmentDto> list(Instant from, Instant to) {
        return appointmentRepository
                .findByUserIdAndStartAtBetweenOrderByStartAtAsc(currentUser.id(), from, to)
                .stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public AppointmentDto get(UUID id) {
        return toDto(owned(id));
    }

    public AppointmentDto create(AppointmentRequest request) {
        UUID userId = currentUser.id();
        List<Document> documents = resolveDocuments(request.documentIds(), userId);
        AppUser user = userRepository.getReferenceById(userId);

        Appointment appointment = Appointment.builder()
                .user(user)
                .title(request.title().trim())
                .location(request.location())
                .description(request.description())
                .startAt(request.startAt())
                .endAt(request.endAt())
                .reminderMinutes(request.reminderMinutes() == null ? 60 : request.reminderMinutes())
                .documents(new ArrayList<>(documents))
                .checklist(new ArrayList<>())
                .build();

        for (Document document : documents) {
            appointment.getChecklist().add(newChecklistItem(appointment, document, appointment.getChecklist().size()));
        }
        return toDto(appointmentRepository.save(appointment));
    }

    public AppointmentDto update(UUID id, AppointmentRequest request) {
        Appointment appointment = owned(id);
        List<Document> documents = resolveDocuments(request.documentIds(), currentUser.id());

        appointment.setTitle(request.title().trim());
        appointment.setLocation(request.location());
        appointment.setDescription(request.description());
        appointment.setStartAt(request.startAt());
        appointment.setEndAt(request.endAt());
        appointment.setReminderMinutes(request.reminderMinutes() == null ? 60 : request.reminderMinutes());
        appointment.getDocuments().clear();
        appointment.getDocuments().addAll(documents);

        Set<UUID> documentIds = new HashSet<>(documents.stream().map(Document::getId).toList());
        appointment.getChecklist().removeIf(item ->
                item.getDocument() != null && !documentIds.contains(item.getDocument().getId()));
        Set<UUID> linkedIds = new HashSet<>(appointment.getChecklist().stream()
                .filter(item -> item.getDocument() != null)
                .map(item -> item.getDocument().getId())
                .toList());
        for (Document document : documents) {
            if (!linkedIds.contains(document.getId())) {
                appointment.getChecklist().add(
                        newChecklistItem(appointment, document, appointment.getChecklist().size()));
            }
        }
        for (int i = 0; i < appointment.getChecklist().size(); i++) {
            appointment.getChecklist().get(i).setSortOrder(i);
        }
        return toDto(appointment);
    }

    public void delete(UUID id) {
        appointmentRepository.delete(owned(id));
    }

    public AppointmentDto addDocument(UUID appointmentId, UUID documentId) {
        Appointment appointment = owned(appointmentId);
        Document document = documentRepository.findByIdAndUserId(documentId, currentUser.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento no encontrado"));
        boolean added = appointment.getDocuments().stream()
                .noneMatch(existing -> existing.getId().equals(documentId));
        if (added) {
            appointment.getDocuments().add(document);
        }
        boolean hasChecklistItem = appointment.getChecklist().stream()
                .anyMatch(item -> item.getDocument() != null && item.getDocument().getId().equals(documentId));
        if (added && !hasChecklistItem) {
            appointment.getChecklist().add(
                    newChecklistItem(appointment, document, appointment.getChecklist().size()));
        }
        return toDto(appointment);
    }

    public AppointmentDto removeDocument(UUID appointmentId, UUID documentId) {
        Appointment appointment = owned(appointmentId);
        boolean removed = appointment.getDocuments().removeIf(document -> document.getId().equals(documentId));
        if (!removed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El documento no está vinculado a la cita");
        }
        appointment.getChecklist().removeIf(item ->
                item.getDocument() != null && item.getDocument().getId().equals(documentId));
        return toDto(appointment);
    }

    public AppointmentDto addChecklistItem(UUID appointmentId, ChecklistRequest request) {
        Appointment appointment = owned(appointmentId);
        int position = appointment.getChecklist().stream()
                .mapToInt(ChecklistItem::getSortOrder)
                .max().orElse(-1) + 1;
        ChecklistItem item = ChecklistItem.builder()
                .appointment(appointment)
                .label(request.label().trim())
                .done(false)
                .sortOrder(position)
                .build();
        appointment.getChecklist().add(item);
        return toDto(appointment);
    }

    public AppointmentDto updateChecklistItem(UUID appointmentId, UUID itemId, ChecklistUpdateRequest request) {
        ChecklistItem item = checklistRepository.findByIdAndUserId(itemId, currentUser.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ítem no encontrado"));
        if (!item.getAppointment().getId().equals(appointmentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ítem no encontrado en esta cita");
        }
        item.setDone(request.done());
        return toDto(owned(appointmentId));
    }

    public AppointmentDto deleteChecklistItem(UUID appointmentId, UUID itemId) {
        ChecklistItem item = checklistRepository.findByIdAndUserId(itemId, currentUser.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ítem no encontrado"));
        if (!item.getAppointment().getId().equals(appointmentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ítem no encontrado en esta cita");
        }
        checklistRepository.delete(item);
        checklistRepository.flush();
        return toDto(owned(appointmentId));
    }

    private List<Document> resolveDocuments(List<UUID> ids, UUID userId) {
        List<UUID> distinctIds = ids.stream().distinct().toList();
        if (distinctIds.isEmpty()) {
            return List.of();
        }
        List<Document> documents = documentRepository.findAllByIdInAndUserId(distinctIds, userId);
        if (documents.size() != distinctIds.size()) {
            throw new IllegalArgumentException("Alguno de los documentos seleccionados no existe");
        }
        return documents;
    }

    private ChecklistItem newChecklistItem(Appointment appointment, Document document, int position) {
        return ChecklistItem.builder()
                .appointment(appointment)
                .document(document)
                .label("Adjuntar: " + document.getTitle())
                .done(false)
                .sortOrder(position)
                .build();
    }

    private Appointment owned(UUID id) {
        return appointmentRepository.findByIdAndUserId(id, currentUser.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada"));
    }

    private AppointmentDto toDto(Appointment appointment) {
        List<ChecklistItemDto> checklist = appointment.getChecklist().stream()
                .map(item -> new ChecklistItemDto(
                        item.getId(),
                        item.getDocument() == null ? null : item.getDocument().getId(),
                        item.getDocument() == null ? null : item.getDocument().getTitle(),
                        item.getLabel(),
                        item.isDone(),
                        item.getSortOrder()))
                .toList();
        return new AppointmentDto(
                appointment.getId(),
                appointment.getTitle(),
                appointment.getLocation(),
                appointment.getDescription(),
                appointment.getStartAt(),
                appointment.getEndAt(),
                appointment.getReminderMinutes(),
                appointment.getDocuments().stream().map(Document::getId).toList(),
                checklist
        );
    }
}
