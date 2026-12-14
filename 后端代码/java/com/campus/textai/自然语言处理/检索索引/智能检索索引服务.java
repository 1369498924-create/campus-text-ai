package com.campus.textai.自然语言处理.检索索引;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.apache.lucene.analysis.cn.smart.SmartChineseAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.similarities.BM25Similarity;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.SearcherFactory;
import org.apache.lucene.search.SearcherManager;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lucene 智能检索索引服务：负责文档写入索引与 BM25 检索
 * 索引目录由 app.lucene.index-dir 指定
 */
@Service
public class 智能检索索引服务 {

    private static final Logger log = LoggerFactory.getLogger(智能检索索引服务.class);

    @Value("${app.lucene.index-dir:./data/index}")
    private String indexDir;

    @Value("${app.lucene.bm25-k1:1.2}")
    private float k1;

    @Value("${app.lucene.bm25-b:0.75}")
    private float b;

    private Directory directory;
    private SmartChineseAnalyzer analyzer;
    private IndexWriter writer;
    private SearcherManager searcherManager;

    @PostConstruct
    public void init() throws IOException {
        Path path = Paths.get(indexDir).toAbsolutePath();
        Files.createDirectories(path);
        directory = FSDirectory.open(path);
        analyzer = new SmartChineseAnalyzer();

        IndexWriterConfig cfg = new IndexWriterConfig(analyzer);
        cfg.setOpenMode(IndexWriterConfig.OpenMode.CREATE_OR_APPEND);
        cfg.setSimilarity(new BM25Similarity(k1, b));
        writer = new IndexWriter(directory, cfg);
        writer.commit();

        searcherManager = new SearcherManager(writer, new SearcherFactory());
        log.info("Lucene 索引已初始化：{}", path);
    }

    /** 写入或更新一条文档索引 */
    public void upsert(Long id, String title, String content, String segContent,
                       String category, String source) throws IOException {
        Document doc = new Document();
        doc.add(new StringField("id", String.valueOf(id), Field.Store.YES));
        doc.add(new TextField("title", title == null ? "" : title, Field.Store.YES));
        doc.add(new TextField("segContent", segContent == null ? "" : segContent, Field.Store.NO));
        doc.add(new StoredField("content", content == null ? "" : content));
        doc.add(new StringField("category", category == null ? "" : category, Field.Store.YES));
        doc.add(new StringField("source", source == null ? "" : source, Field.Store.YES));

        writer.updateDocument(new Term("id", String.valueOf(id)), doc);
        writer.commit();
        searcherManager.maybeRefresh();
    }

    /**
     * 批量灌入时用的写法：不逐条提交，等调用方在最后统一 flush。
     * 501 条这样重建从 28 秒降到 1 秒级。
     */
    public void upsertNoCommit(Long id, String title, String content, String segContent,
                               String category, String source) throws IOException {
        Document doc = new Document();
        doc.add(new StringField("id", String.valueOf(id), Field.Store.YES));
        doc.add(new TextField("title", title == null ? "" : title, Field.Store.YES));
        doc.add(new TextField("segContent", segContent == null ? "" : segContent, Field.Store.NO));
        doc.add(new StoredField("content", content == null ? "" : content));
        doc.add(new StringField("category", category == null ? "" : category, Field.Store.YES));
        doc.add(new StringField("source", source == null ? "" : source, Field.Store.YES));
        writer.updateDocument(new Term("id", String.valueOf(id)), doc);
    }

    /** 提交并刷新检索器，配合 upsertNoCommit 使用 */
    public void flush() throws IOException {
        writer.commit();
        searcherManager.maybeRefresh();
    }

    /** 删除一条文档索引：语料被删除时同步调用，避免数据库删了检索里还搜得到 */
    public void 删除(Long id) throws IOException {
        if (id == null) {
            return;
        }
        writer.deleteDocuments(new Term("id", String.valueOf(id)));
        writer.commit();
        searcherManager.maybeRefresh();
    }

    /** BM25 检索：返回命中列表（含得分与高亮片段） */
    public List<Map<String, Object>> search(String keyword, int topK) throws Exception {
        return searchWithTotal(keyword, topK).hits();
    }

    /**
     * BM25 检索 + 精确命中总数
     * <p>
     * 页面上的"命中 N 条"原来只是"我取回了几条"，命中 200 条也只显示 topK，
     * 看起来像是检索不全。这里用 searcher.count(query) 单独算一遍真实命中数，
     * 再附上本次实际返回的条数，前端就能说清"共命中 N 条，显示前 K 条"。
     */
    public 检索结果 searchWithTotal(String keyword, int topK) throws Exception {
        List<Map<String, Object>> list = new ArrayList<>();
        if (keyword == null || keyword.isBlank()) {
            return new 检索结果(0, list);
        }
        searcherManager.maybeRefresh();
        IndexSearcher searcher = searcherManager.acquire();
        try {
            // 标题命中加权：问题里出现“国家奖学金”这类关键词时，通知类文档比同题 FAQ 更该排在前面
            Map<String, Float> boosts = new LinkedHashMap<>();
            boosts.put("title", 2.0f);
            boosts.put("segContent", 1.0f);
            MultiFieldQueryParser parser = new MultiFieldQueryParser(
                    new String[]{"title", "segContent"}, analyzer, boosts);
            parser.setDefaultOperator(QueryParser.Operator.OR);
            Query query = parser.parse(QueryParser.escape(keyword));

            int 总数 = searcher.count(query);
            TopDocs topDocs = searcher.search(query, Math.max(1, topK));

            for (ScoreDoc sd : topDocs.scoreDocs) {
                Document d = searcher.storedFields().document(sd.doc);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("docId", d.get("id"));
                m.put("title", d.get("title"));
                m.put("category", d.get("category"));
                m.put("source", d.get("source"));
                m.put("score", Math.round(sd.score * 10000) / 10000.0);
                m.put("snippet", snippet(d.get("content"), keyword, 120));
                list.add(m);
            }
            return new 检索结果(总数, list);
        } finally {
            searcherManager.release(searcher);
        }
    }

    /** 检索结果：真实命中总数 + 本次取回的明细 */
    public record 检索结果(int 总数, List<Map<String, Object>> hits) {
    }

    /** 从原文中截取围绕关键词的片段 */
    private String snippet(String content, String keyword, int len) {
        if (content == null || content.isEmpty()) {
            return "";
        }
        int pos = content.indexOf(keyword);
        if (pos < 0) {
            return content.length() <= len ? content : content.substring(0, len) + "…";
        }
        int start = Math.max(0, pos - len / 3);
        int end = Math.min(content.length(), start + len);
        return (start > 0 ? "…" : "") + content.substring(start, end) + (end < content.length() ? "…" : "");
    }

    /** 索引中的文档总数 */
    public int docCount() throws IOException {
        searcherManager.maybeRefresh();
        IndexSearcher searcher = searcherManager.acquire();
        try {
            return searcher.getIndexReader().numDocs();
        } finally {
            searcherManager.release(searcher);
        }
    }

    /** 清空全部索引，供“重建索引”使用 */
    public void deleteAll() throws IOException {
        writer.deleteAll();
        writer.commit();
        searcherManager.maybeRefresh();
    }

    @PreDestroy
    public void destroy() throws IOException {
        if (searcherManager != null) {
            searcherManager.close();
        }
        if (writer != null) {
            writer.close();
        }
        if (directory != null) {
            directory.close();
        }
        log.info("Lucene 索引已关闭");
    }
}
