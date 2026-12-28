package com.example.documentos.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkClientException;

@Service
@Primary
public class ResilientFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(ResilientFileStorageService.class);

    private final S3FileStorageService s3;
    private final LocalFileStorageService local;

    public ResilientFileStorageService(S3FileStorageService s3, LocalFileStorageService local) {
        this.s3 = s3;
        this.local = local;
    }

    @Override
    public void store(String key, byte[] content, String contentType) {
        try {
            s3.store(key, content, contentType);
        } catch (SdkClientException e) {
            log.warn("MinIO no disponible; guardando {} en almacenamiento local: {}", key, e.getMessage());
            local.store(key, content, contentType);
        }
    }

    @Override
    public byte[] load(String key) {
        if (local.exists(key)) {
            return local.load(key);
        }
        try {
            return s3.load(key);
        } catch (SdkClientException e) {
            log.error("MinIO no disponible y sin copia local de {}", key, e);
            throw new IllegalStateException("El archivo no está disponible temporalmente en el almacenamiento");
        }
    }

    @Override
    public void delete(String key) {
        boolean hadLocalCopy = local.exists(key);
        if (hadLocalCopy) {
            local.delete(key);
        }
        try {
            s3.delete(key);
        } catch (SdkClientException e) {
            if (!hadLocalCopy) {
                throw e;
            }
            log.debug("MinIO no disponible al eliminar {}; solo se borró la copia local", key);
        }
    }
}
