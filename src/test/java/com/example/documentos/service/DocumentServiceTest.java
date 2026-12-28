package com.example.documentos.service;

import com.example.documentos.domain.AppUser;
import com.example.documentos.domain.Category;
import com.example.documentos.domain.Document;
import com.example.documentos.dto.DocumentDto;
import com.example.documentos.repository.AppUserRepository;
import com.example.documentos.repository.CategoryRepository;
import com.example.documentos.repository.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock private DocumentRepository documentRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private AppUserRepository userRepository;
    @Mock private FileStorageService storage;
    @Mock private CurrentUser currentUser;

    private DocumentService service;
    private final UUID userId = UUID.randomUUID();
    private final byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};

    @BeforeEach
    void setUp() {
        service = new DocumentService(documentRepository, categoryRepository, userRepository,
                storage, currentUser, 100L);
    }

    @Test
    void rejectsUnsupportedContentType() {
        MockMultipartFile file = new MockMultipartFile("file", "nota.txt", "text/plain", "hola".getBytes());
        assertThrows(IllegalArgumentException.class, () -> service.upload(file, UUID.randomUUID(), null, null));
        verifyNoInteractions(storage);
    }

    @Test
    void rejectsFileWhoseContentDoesNotMatchMimeType() {
        MockMultipartFile file = new MockMultipartFile("file", "falso.png", "image/png", "%PDF-1.7".getBytes());
        assertThrows(IllegalArgumentException.class, () -> service.upload(file, UUID.randomUUID(), null, null));
        verifyNoInteractions(storage);
    }

    @Test
    void storesAndRegistersValidPng() {
        UUID categoryId = UUID.randomUUID();
        Category category = Category.builder().id(categoryId).name("Contrato de luz").build();
        when(currentUser.id()).thenReturn(userId);
        when(categoryRepository.findByIdAndUserId(categoryId, userId)).thenReturn(Optional.of(category));
        when(userRepository.getReferenceById(userId)).thenReturn(AppUser.builder().id(userId).build());
        when(documentRepository.save(any(Document.class))).thenAnswer(invocation -> {
            Document document = invocation.getArgument(0);
            document.setId(UUID.randomUUID());
            return document;
        });

        MockMultipartFile file = new MockMultipartFile("file", "luz.png", "image/png", png);
        DocumentDto result = service.upload(file, categoryId, "Factura luz", null);

        assertEquals("Factura luz", result.title());
        assertEquals(categoryId, result.categoryId());
        verify(storage).store(contains("users/" + userId), eq(png), eq("image/png"));
    }

    @Test
    void rejectsFileBiggerThanConfiguredLimit() {
        UUID categoryId = UUID.randomUUID();

        byte[] big = new byte[101];
        System.arraycopy(png, 0, big, 0, png.length);
        MockMultipartFile file = new MockMultipartFile("file", "grande.png", "image/png", big);

        assertThrows(IllegalArgumentException.class, () -> service.upload(file, categoryId, null, null));
    }
}
