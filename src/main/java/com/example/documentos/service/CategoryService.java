package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.domain.Category;
import com.example.documentos.domain.Document;
import com.example.documentos.dto.CategoryDto;
import com.example.documentos.dto.CategoryRequest;
import com.example.documentos.dto.DocumentDto;
import com.example.documentos.dto.FolderContentsDto;
import com.example.documentos.repository.AppUserRepository;
import com.example.documentos.repository.CategoryRepository;
import com.example.documentos.repository.DocumentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@Transactional
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final DocumentRepository documentRepository;
    private final AppUserRepository userRepository;
    private final CurrentUser currentUser;
    private final FileStorageService storage;

    public CategoryService(CategoryRepository categoryRepository,
                           DocumentRepository documentRepository,
                           AppUserRepository userRepository,
                           CurrentUser currentUser,
                           FileStorageService storage) {
        this.categoryRepository = categoryRepository;
        this.documentRepository = documentRepository;
        this.userRepository = userRepository;
        this.currentUser = currentUser;
        this.storage = storage;
    }

    @Transactional(readOnly = true)
    public List<CategoryDto> list() {
        return categoryRepository.findByUserIdOrderByNameAsc(currentUser.id()).stream()
                .map(this::toDto)
                .toList();
    }

    public CategoryDto create(CategoryRequest request) {
        UUID userId = currentUser.id();
        Category parent = request.parentId() == null ? null : owned(request.parentId());
        ensureUniqueName(userId, request.parentId(), request.name().trim(), null);

        Category category = Category.builder()
                .user(userReference(userId))
                .parent(parent)
                .name(request.name().trim())
                .color(request.color())
                .icon(request.icon())
                .description(request.description())
                .build();
        return toDto(categoryRepository.save(category));
    }

    public CategoryDto update(UUID id, CategoryRequest request) {
        Category category = owned(id);
        UUID userId = currentUser.id();
        UUID newParentId = request.parentId();

        if (id.equals(newParentId)) {
            throw new IllegalArgumentException("Una carpeta no puede ser su propia subcarpeta");
        }
        if (newParentId != null) {
            ensureNotDescendant(newParentId, id);
        }
        ensureUniqueName(userId, newParentId, request.name().trim(), id);

        category.setName(request.name().trim());
        category.setParent(newParentId == null ? null : owned(newParentId));
        category.setColor(request.color());
        category.setIcon(request.icon());
        category.setDescription(request.description());
        return toDto(category);
    }

    @Transactional(readOnly = true)
    public FolderContentsDto contents(UUID id) {
        Category category = owned(id);
        Set<UUID> folderIds = descendantIds(id);
        List<DocumentDto> documents = documentRepository.findAllByCategoryIdIn(List.copyOf(folderIds)).stream()
                .sorted(Comparator.comparing(Document::getTitle, String.CASE_INSENSITIVE_ORDER))
                .map(this::toDocumentDto)
                .toList();
        return new FolderContentsDto(id, category.getName(), folderIds.size() - 1, documents);
    }

    public void delete(UUID id, boolean cascade) {
        Category category = owned(id);
        if (!cascade) {
            if (categoryRepository.countByParentId(id) > 0) {
                throw new IllegalStateException("Elimina primero las subcarpetas de esta carpeta");
            }
            if (documentRepository.countByCategoryId(id) > 0) {
                throw new IllegalStateException("Esta carpeta contiene documentos; muévelos antes de eliminarla");
            }
            categoryRepository.delete(category);
            return;
        }

        Set<UUID> folderIds = descendantIds(id);
        List<Document> documents = documentRepository.findAllByCategoryIdIn(List.copyOf(folderIds));
        for (Document document : documents) {
            try {
                storage.delete(document.getStorageKey());
            } catch (RuntimeException e) {
                log.warn("No se pudo borrar el archivo {}", document.getStorageKey(), e);
            }
        }
        documentRepository.deleteAllInBatch(documents);
        categoryRepository.delete(category);
    }

    private Set<UUID> descendantIds(UUID rootId) {
        Map<UUID, List<Category>> childrenByParent = categoryRepository.findAllByUserId(currentUser.id()).stream()
                .filter(category -> category.getParent() != null)
                .collect(Collectors.groupingBy(category -> category.getParent().getId()));
        Set<UUID> ids = new LinkedHashSet<>();
        Deque<UUID> pending = new ArrayDeque<>();
        pending.add(rootId);
        while (!pending.isEmpty()) {
            UUID current = pending.remove();
            if (ids.add(current)) {
                childrenByParent.getOrDefault(current, List.of())
                        .forEach(child -> pending.add(child.getId()));
            }
        }
        return ids;
    }

    private DocumentDto toDocumentDto(Document document) {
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

    private Category owned(UUID id) {
        return categoryRepository.findByIdAndUserId(id, currentUser.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Carpeta no encontrada"));
    }

    private void ensureUniqueName(UUID userId, UUID parentId, String name, UUID excludeId) {
        List<Category> siblings = parentId == null
                ? categoryRepository.findByUserIdAndParentIsNull(userId)
                : categoryRepository.findByUserIdAndParentId(userId, parentId);
        boolean exists = siblings.stream()
                .anyMatch(c -> !c.getId().equals(excludeId) && c.getName().equalsIgnoreCase(name));
        if (exists) {
            throw new IllegalArgumentException("Ya existe una carpeta con ese nombre en este nivel");
        }
    }

    private void ensureNotDescendant(UUID candidateParentId, UUID categoryId) {
        Category current = owned(candidateParentId);
        while (current.getParent() != null) {
            if (current.getParent().getId().equals(categoryId)) {
                throw new IllegalArgumentException("No se puede mover una carpeta dentro de su propia subcarpeta");
            }
            current = current.getParent();
        }
        if (current.getId().equals(categoryId)) {
            throw new IllegalArgumentException("Una carpeta no puede ser su propia subcarpeta");
        }
    }

    private AppUser userReference(UUID id) {
        return userRepository.getReferenceById(id);
    }

    private CategoryDto toDto(Category category) {
        return new CategoryDto(
                category.getId(),
                category.getParent() == null ? null : category.getParent().getId(),
                category.getName(),
                category.getColor(),
                category.getIcon(),
                category.getDescription()
        );
    }
}
