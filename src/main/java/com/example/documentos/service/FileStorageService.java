package com.example.documentos.service;

public interface FileStorageService {
    void store(String key, byte[] content, String contentType);

    byte[] load(String key);

    void delete(String key);
}
