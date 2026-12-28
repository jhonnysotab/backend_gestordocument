package com.example.documentos.repository;

import com.example.documentos.domain.Document;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    Optional<Document> findByIdAndUserId(UUID id, UUID userId);

    long countByCategoryId(UUID categoryId);

    List<Document> findAllByCategoryId(UUID categoryId);

    List<Document> findAllByCategoryIdIn(List<UUID> categoryIds);

    List<Document> findAllByIdInAndUserId(List<UUID> ids, UUID userId);

    @Query("""
            select d from Document d
            where d.user.id = :userId
              and (:categoryId is null or d.category.id = :categoryId)
              and (:query is null or :query = ''
                   or lower(d.title) like lower(concat('%', :query, '%'))
                   or lower(coalesce(d.description, '')) like lower(concat('%', :query, '%')))
            """)
    Page<Document> search(@Param("userId") UUID userId,
                          @Param("categoryId") UUID categoryId,
                          @Param("query") String query,
                          Pageable pageable);
}
