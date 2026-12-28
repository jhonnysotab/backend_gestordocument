package com.example.documentos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class GestorDocumentosApplication {
    public static void main(String[] args) {
        SpringApplication.run(GestorDocumentosApplication.class, args);
    }
}
