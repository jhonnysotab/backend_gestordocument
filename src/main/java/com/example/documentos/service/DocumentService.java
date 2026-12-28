package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.domain.Category;
import com.example.documentos.domain.Document;
import com.example.documentos.dto.DocumentDto;
import com.example.documentos.repository.AppUserRepository;
import com.example.documentos.repository.CategoryRepository;
import com.example.documentos.repository.DocumentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@Transactional
public class DocumentService {

    private static final Map<String, String> EXTENSIONS = Map.of(
            "application/pdf", ".pdf",
            "image/jpeg", ".jpg",
            "image/png", ".png"
    );

    private static final Set<String> STATUSES = Set.of("DISPONIBLE", "EN_REVISION", "ARCHIVADO");

    private final DocumentRepository documentRepository;
    private final CategoryRepository categoryRepository;
    private final AppUserRepository userRepository;
    private final FileStorageService storage;
    private final CurrentUser currentUser;
    private final long maxFileSize;

    public DocumentService(DocumentRepository documentRepository,
                           CategoryRepository categoryRepository,
                           AppUserRepository userRepository,
                           FileStorageService storage,
                           CurrentUser currentUser,
                           @Value("${app.max-file-size}") long maxFileSize) {
        this.documentRepository = documentRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.storage = storage;
        this.currentUser = currentUser;
        this.maxFileSize = maxFileSize;
    }

    @Transactional(readOnly = true)
    public Page<DocumentDto> list(UUID categoryId, String query, Pageable pageable) {
        return documentRepository.search(currentUser.id(), categoryId, query, pageable)
                .map(this::toDto);
    }

    @Transactional(readOnly = true)
    public DocumentDto get(UUID id) {
        return toDto(owned(id));
    }

    public DocumentDto updateStatus(UUID id, String status) {
        Document document = owned(id);
        document.setStatus(normalizeStatus(status));
        return toDto(document);
    }

    @Transactional(readOnly = true)
    public StoredFile download(UUID id) {
        Document document = owned(id);
        return new StoredFile(
                document.getOriginalFilename(),
                document.getContentType(),
                storage.load(document.getStorageKey())
        );
    }

    public DocumentDto upload(MultipartFile file, UUID categoryId, String title, String description) {
        return upload(file, categoryId, title, description, "DISPONIBLE");
    }

    public DocumentDto upload(MultipartFile file, UUID categoryId, String title, String description, String status) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Selecciona un archivo PDF, JPG o PNG");
        }
        if (categoryId == null) {
            throw new IllegalArgumentException("Selecciona una carpeta");
        }
        String contentType = file.getContentType();
        byte[] header;
        try (InputStream input = file.getInputStream()) {
            header = input.readNBytes(8);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer el archivo", e);
        }
        validateFile(contentType, file.getSize(), header);

        UUID userId = currentUser.id();
        Category category = categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Carpeta no encontrada"));

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer el archivo", e);
        }

        String normalizedStatus = normalizeStatus(status);
        String extension = EXTENSIONS.get(contentType);
        String key = "users/" + userId + "/" + UUID.randomUUID() + extension;
        storage.store(key, content, contentType);

        try {
            Document document = Document.builder()
                    .user(userRepository.getReferenceById(userId))
                    .category(category)
                    .title(title == null || title.isBlank() ? cleanFilename(file.getOriginalFilename()) : title.trim())
                    .description(description)
                    .originalFilename(cleanFilename(file.getOriginalFilename()))
                    .storageKey(key)
                    .contentType(contentType)
                    .sizeBytes(content.length)
                    .status(normalizedStatus)
                    .build();
            return toDto(documentRepository.save(document));
        } catch (RuntimeException e) {
            try {
                storage.delete(key);
            } catch (RuntimeException cleanupError) {
                log.warn("No se pudo eliminar el objeto huérfano {}", key, cleanupError);
            }
            throw e;
        }
    }

    public void delete(UUID id) {
        Document document = owned(id);
        documentRepository.delete(document);
        try {
            storage.delete(document.getStorageKey());
        } catch (RuntimeException e) {
            log.error("El documento se eliminó de la BD pero no se pudo borrar {}", document.getStorageKey(), e);
        }
    }

    private void validateFile(String contentType, long size, byte[] header) {
        if (contentType == null || !EXTENSIONS.containsKey(contentType)) {
            throw new IllegalArgumentException("Solo se permiten archivos PDF, JPG o PNG");
        }
        if (size > maxFileSize) {
            throw new IllegalArgumentException("El archivo supera el tamaño máximo permitido");
        }
        boolean valid = switch (contentType) {
            case "application/pdf" -> startsWith(header, new byte[]{'%', 'P', 'D', 'F'});
            case "image/jpeg" -> startsWith(header, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
            case "image/png" -> startsWith(header, new byte[]{(byte) 0x89, 'P', 'N', 'G'});
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("El contenido del archivo no coincide con su tipo MIME");
        }
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return "DISPONIBLE";
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("Estado no válido");
        }
        return normalized;
    }

    private boolean startsWith(byte[] actual, byte[] expected) {
        if (actual.length < expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (actual[i] != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private String cleanFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "documento";
        }
        String normalized = filename.replace('\\', '/');
        String name = normalized.substring(normalized.lastIndexOf('/') + 1);
        return name.isEmpty() ? "documento" : name;
    }

    private Document owned(UUID id) {
        return documentRepository.findByIdAndUserId(id, currentUser.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento no encontrado"));
    }

    private DocumentDto toDto(Document document) {
        return new DocumentDto(
                document.getId(),
                document.getCategory().getId(),
                document.getTitle(),
                document.getDescription(),
                document.getOriginalFilename(),
                document.getContentType(),
                document.getSizeBytes(),
                document.getStatus(),
                document.getUploadedAt()
        );
    }

    public record StoredFile(String filename, String contentType, byte[] content) {
    }
}
