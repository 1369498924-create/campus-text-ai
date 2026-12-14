package com.campus.textai.repository;

import com.campus.textai.entity.文档;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface 文档仓库 extends JpaRepository<文档, Long> {

    Page<文档> findByDeletedFalse(Pageable pageable);

    List<文档> findByCategoryAndDeletedFalse(String category);

    List<文档> findAllByDeletedFalse();

    long countByDeletedFalse();

    /** 判断库中是否已有完全相同的标题与正文（用于导入去重） */
    boolean existsByTitleAndContentAndDeletedFalse(String title, String content);
}
