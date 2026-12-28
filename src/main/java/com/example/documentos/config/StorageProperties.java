package com.example.documentos.config;

import com.example.documentos.service.CurrentUser;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("storage")
public record StorageProperties(
        String endpoint,
        String region,
        String accessKey,
        String secretKey,
        String bucket,
        String localPath
) {
}
