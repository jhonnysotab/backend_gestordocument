package com.example.documentos.web;

import com.example.documentos.dto.AppointmentDto;
import com.example.documentos.dto.AppointmentRequest;
import com.example.documentos.dto.ChecklistItemDto;
import com.example.documentos.dto.ChecklistRequest;
import com.example.documentos.dto.ChecklistUpdateRequest;
import com.example.documentos.service.AppointmentService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/appointments")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @GetMapping
    public List<AppointmentDto> list(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return appointmentService.list(from, to);
    }

    @GetMapping("/{id}")
    public AppointmentDto get(@PathVariable UUID id) {
        return appointmentService.get(id);
    }

    @PostMapping
    public ResponseEntity<AppointmentDto> create(@Valid @RequestBody AppointmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(appointmentService.create(request));
    }

    @PutMapping("/{id}")
    public AppointmentDto update(@PathVariable UUID id, @Valid @RequestBody AppointmentRequest request) {
        return appointmentService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        appointmentService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/documents/{documentId}")
    public AppointmentDto addDocument(@PathVariable UUID id, @PathVariable UUID documentId) {
        return appointmentService.addDocument(id, documentId);
    }

    @DeleteMapping("/{id}/documents/{documentId}")
    public AppointmentDto removeDocument(@PathVariable UUID id, @PathVariable UUID documentId) {
        return appointmentService.removeDocument(id, documentId);
    }

    @PostMapping("/{id}/checklist")
    public AppointmentDto addChecklistItem(@PathVariable UUID id, @Valid @RequestBody ChecklistRequest request) {
        return appointmentService.addChecklistItem(id, request);
    }

    @PatchMapping("/{id}/checklist/{itemId}")
    public AppointmentDto updateChecklistItem(@PathVariable UUID id,
                                              @PathVariable UUID itemId,
                                              @Valid @RequestBody ChecklistUpdateRequest request) {
        return appointmentService.updateChecklistItem(id, itemId, request);
    }

    @DeleteMapping("/{id}/checklist/{itemId}")
    public AppointmentDto deleteChecklistItem(@PathVariable UUID id, @PathVariable UUID itemId) {
        return appointmentService.deleteChecklistItem(id, itemId);
    }
}
