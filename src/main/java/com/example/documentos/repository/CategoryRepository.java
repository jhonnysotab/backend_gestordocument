package com.example.documentos.repository;

import com.example.documentos.domain.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {
    List<Category> findByUserIdOrderByNameAsc(UUID userId);

    List<Category> findAllByUserId(UUID userId);

    List<Category> findByUserIdAndParentIsNull(UUID userId);

    List<Category> findByUserIdAndParentId(UUID userId, UUID parentId);

    long countByParentId(UUID parentId);

    Optional<Category> findByIdAndUserId(UUID id, UUID userId);
}
