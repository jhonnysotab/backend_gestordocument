package com.example.documentos.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.exception.SdkClientException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResilientFileStorageServiceTest {

    @Mock private S3FileStorageService s3;
    @Mock private LocalFileStorageService local;

    private ResilientFileStorageService storage;

    @BeforeEach
    void setUp() {
        storage = new ResilientFileStorageService(s3, local);
    }

    @Test
    void storesLocallyWhenMinIOIsUnavailable() {
        doThrow(SdkClientException.create("sin conexión"))
                .when(s3).store("users/1/a.pdf", new byte[]{1}, "application/pdf");

        storage.store("users/1/a.pdf", new byte[]{1}, "application/pdf");

        verify(local).store("users/1/a.pdf", new byte[]{1}, "application/pdf");
    }

    @Test
    void loadsLocalCopyBeforeTryingMinIO() {
        when(local.exists("users/1/a.pdf")).thenReturn(true);
        when(local.load("users/1/a.pdf")).thenReturn(new byte[]{2});

        assertArrayEquals(new byte[]{2}, storage.load("users/1/a.pdf"));
        verifyNoInteractions(s3);
    }

    @Test
    void deletesLocalCopyEvenWhenMinIOIsUnavailable() {
        when(local.exists("users/1/a.pdf")).thenReturn(true);
        doThrow(SdkClientException.create("sin conexión")).when(s3).delete("users/1/a.pdf");

        assertDoesNotThrow(() -> storage.delete("users/1/a.pdf"));

        verify(local).delete("users/1/a.pdf");
    }
}
