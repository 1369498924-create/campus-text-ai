package com.campus.textai.repository;

import com.campus.textai.entity.Document;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DocumentRepository extends JpaRepository<Document, Long> {

    Page<Document> findByDeletedFalse(Pageable pageable);

    List<Document> findByCategoryAndDeletedFalse(String category);

    List<Document> findAllByDeletedFalse();

    long countByDeletedFalse();

    /** 判断库中是否已有完全相同的标题与正文（用于导入去重） */
    boolean existsByTitleAndContentAndDeletedFalse(String title, String content);
}
