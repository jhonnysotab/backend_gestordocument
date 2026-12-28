package com.example.documentos.web;

import com.example.documentos.dto.DocumentDto;
import com.example.documentos.dto.DocumentStatusRequest;
import com.example.documentos.dto.PageDto;
import com.example.documentos.service.DocumentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @GetMapping
    public PageDto<DocumentDto> list(@RequestParam(required = false) UUID categoryId,
                                     @RequestParam(required = false) String query,
                                     Pageable pageable) {
        return PageDto.from(documentService.list(categoryId, query, pageable));
    }

    @GetMapping("/{id}")
    public DocumentDto get(@PathVariable UUID id) {
        return documentService.get(id);
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<byte[]> download(@PathVariable UUID id) {
        DocumentService.StoredFile file = documentService.download(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(file.filename()).build().toString())
                .body(file.content());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentDto> upload(@RequestPart("file") MultipartFile file,
                                              @RequestParam UUID categoryId,
                                              @RequestParam(required = false) @Size(max = 200) String title,
                                              @RequestParam(required = false) @Size(max = 1000) String description,
                                               @RequestParam(required = false) String status) {
        return ResponseEntity.status(201).body(documentService.upload(file, categoryId, title, description, status));
    }

    @PatchMapping("/{id}/status")
    public DocumentDto updateStatus(@PathVariable UUID id, @Valid @RequestBody DocumentStatusRequest request) {
        return documentService.updateStatus(id, request.status());
    }


    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        documentService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
