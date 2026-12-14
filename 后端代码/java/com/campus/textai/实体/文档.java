package com.campus.textai.实体;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 语料文档实体：一条原始文本（校园通知 / 新闻 / 评论 / FAQ）
 */
@Entity
@Table(name = "文档")
public class 文档 {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "编号")
    private Long id;

    /** 标题 */
    @Column(name = "标题", length = 200)
    private String title;

    /** 原文正文 */
    @Column(name = "正文", columnDefinition = "LONGTEXT")
    private String content;

    /** 分词后的文本（空格分隔，用于建索引与 BM25 检索） */
    @Column(name = "分词内容", columnDefinition = "LONGTEXT")
    private String segContent;

    /** 主题分类标签 */
    @Column(name = "分类", length = 50)
    private String category;

    /** 来源：通知公告 / 校园新闻 / 评论 / FAQ */
    @Column(name = "来源", length = 50)
    private String source;

    /** 逻辑删除标记 */
    @Column(name = "已删除")
    private Boolean deleted = false;

    @Column(name = "创建时间")
    private LocalDateTime createdAt;

    @Column(name = "更新时间")
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getSegContent() {
        return segContent;
    }

    public void setSegContent(String segContent) {
        this.segContent = segContent;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public Boolean getDeleted() {
        return deleted;
    }

    public void setDeleted(Boolean deleted) {
        this.deleted = deleted;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
