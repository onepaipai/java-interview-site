package dev.interview.knowledge;

import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.interview.question.QuestionService;
import dev.interview.shared.KnowledgeChanged;
import dev.interview.shared.OperationalMetrics;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class KnowledgeService {

  private final JdbcTemplate db;
  private final QuestionService questions;
  private final ModelClient model;
  private final KnowledgeIndex index;
  private final KnowledgeSearch search;
  private final ObjectMapper json;
  private final ApplicationEventPublisher events;
  private final TransactionTemplate transaction;

  @Value("${app.knowledge.max-characters:5000000}")
  long maxCharacters = 5000000;

  @Value("${app.knowledge.max-chunks:10000}")
  int maxChunks = 10000;

  @org.springframework.beans.factory.annotation.Autowired
  OperationalMetrics metrics;

  KnowledgeService(
    JdbcTemplate db,
    QuestionService questions,
    ModelClient model,
    KnowledgeIndex index,
    KnowledgeSearch search,
    ObjectMapper json,
    ApplicationEventPublisher events,
    PlatformTransactionManager manager
  ) {
    this.db = db;
    this.questions = questions;
    this.model = model;
    this.index = index;
    this.search = search;
    this.json = json;
    this.events = events;
    this.transaction = new TransactionTemplate(manager);
  }

  @jakarta.annotation.PostConstruct
  void validateCapacity() {
    if (maxCharacters < 1 || maxChunks < 1) throw new IllegalArgumentException(
      "知识库容量预算必须为正数"
    );
  }

  public record Source(
    long id,
    String key,
    String title,
    Long questionId,
    int chunk,
    String content,
    double score
  ) {}

  /** 显式重建索引，供运维与外部数据库变更使用。 */
  public void sync() {
    index.refresh(true);
  }

  public Map<String, Object> status() {
    index.refresh(false);
    return Map.of(
      "enabled",
      model.ready(),
      "model",
      model.model,
      "embeddingConfigured",
      !model.embeddingModel.isBlank(),
      "chunks",
      db.queryForObject("SELECT COUNT(*) FROM ai_chunks", Long.class),
      "vectors",
      db.queryForObject(
        "SELECT COUNT(*) FROM ai_chunks WHERE embedding IS NOT NULL AND embedding_model=?",
        Long.class,
        model.embeddingIdentity()
      ),
      "documents",
      db.queryForObject("SELECT COUNT(*) FROM ai_documents", Long.class)
    );
  }

  public record LibrarySource(
    String key,
    String title,
    String kind,
    Long questionId,
    long chunks
  ) {}

  private static final String SOURCE_GROUP =
    "SELECT source_key,MAX(title) AS title,MAX(question_id) AS question_id,COUNT(*) AS chunks FROM ai_chunks GROUP BY source_key";
  private static final String SOURCE_KIND =
    "CASE WHEN question_id IS NOT NULL THEN 'question' WHEN source_key LIKE 'upload:%' THEN 'upload' ELSE 'reference' END";

  public Map<String, Object> sources(String kind, String query, int page, int size) {
    if (
      !List.of("all", "question", "reference", "upload").contains(kind) ||
      query.length() > 200 ||
      page < 1 ||
      page > 100000 ||
      size < 1 ||
      size > 50
    ) throw new IllegalArgumentException("来源筛选或分页参数无效");
    index.refresh(false);
    var counts = new LinkedHashMap<String, Long>();
    for (String type : List.of("question", "reference", "upload")) counts.put(type, 0L);
    db.query(
      "SELECT " +
        SOURCE_KIND +
        " AS kind,COUNT(*) AS total FROM (" +
        SOURCE_GROUP +
        ") s GROUP BY " +
        SOURCE_KIND,
      row -> {
        counts.put(row.getString("kind"), row.getLong("total"));
      }
    );
    String from = " FROM (" + SOURCE_GROUP + ") s WHERE 1=1";
    var args = new ArrayList<Object>();
    if (!kind.equals("all")) {
      from += " AND " + SOURCE_KIND + "=?";
      args.add(kind);
    }
    if (!query.isBlank()) {
      from += " AND LOWER(title) LIKE ? ESCAPE '!'";
      args.add(QuestionService.searchTerm(query.strip()));
    }
    long total = db.queryForObject("SELECT COUNT(*)" + from, Long.class, args.toArray());
    args.add(size);
    args.add((page - 1) * size);
    var items = db.query(
      "SELECT source_key,title,question_id,chunks" +
        from +
        " ORDER BY CASE WHEN source_key LIKE 'upload:%' THEN 0 WHEN question_id IS NOT NULL THEN 1 ELSE 2 END,LOWER(title),source_key LIMIT ? OFFSET ?",
      (row, n) -> {
        Long questionId = row.getObject("question_id") == null ? null : row.getLong("question_id");
        String key = row.getString("source_key");
        return new LibrarySource(
          key,
          row.getString("title"),
          questionId != null ? "question" : key.startsWith("upload:") ? "upload" : "reference",
          questionId,
          row.getLong("chunks")
        );
      },
      args.toArray()
    );
    return Map.of("items", items, "total", total, "page", page, "size", size, "counts", counts);
  }

  public List<Map<String, Object>> documents() {
    return db.queryForList(
      "SELECT id,title,CHAR_LENGTH(content) AS characters,created_at FROM ai_documents ORDER BY id DESC"
    );
  }

  public KnowledgeIndex.Source source(String key) {
    return index.source(key);
  }

  public synchronized long add(String title, String text) {
    if (
      title == null ||
      title.isBlank() ||
      title.length() > 200 ||
      text == null ||
      text.isBlank() ||
      text.length() > 500000
    ) throw new ResponseStatusException(BAD_REQUEST, "标题为 1–200 字，文档为 1–500000 字");
    index.refresh(false);
    // 释放单实例上传锁前先提交，包含 AFTER_COMMIT 通知。
    return transaction.execute(status -> {
      if (db.queryForObject("SELECT COUNT(*) FROM ai_documents", Integer.class) >= 50) {
        throw new ResponseStatusException(BAD_REQUEST, "知识库最多上传 50 份文档");
      }
      long characters = db.queryForObject(
        "SELECT COALESCE(SUM(CHAR_LENGTH(content)),0) FROM ai_documents",
        Long.class
      );
      long chunks = db.queryForObject("SELECT COUNT(*) FROM ai_chunks", Long.class);
      if (
        characters + text.length() > maxCharacters ||
        chunks + KnowledgeText.split(text).size() > maxChunks
      ) {
        throw new ResponseStatusException(BAD_REQUEST, "知识库容量预算不足，请精简或删除旧资料");
      }
      long id = questions.insert(
        "INSERT INTO ai_documents(title,content) VALUES(?,?)",
        title.strip(),
        text
      );
      events.publishEvent(new KnowledgeChanged("upload:" + id));
      return id;
    });
  }

  @Transactional
  public void delete(long id) {
    if (db.update("DELETE FROM ai_documents WHERE id=?", id) == 0) {
      throw new ResponseStatusException(NOT_FOUND, "文档不存在");
    }
    events.publishEvent(new KnowledgeChanged("upload:" + id));
  }

  public List<Source> search(String query, boolean semantic) {
    return search.search(query, semantic);
  }

  public Map<String, Integer> embedAll() {
    index.refresh(false);
    var rows = db.queryForList(
      "SELECT id,content,fingerprint FROM ai_chunks WHERE embedding IS NULL OR embedding_model<>? ORDER BY id LIMIT 16",
      model.embeddingIdentity()
    );
    int done = 0;
    if (!rows.isEmpty()) {
      var vectors = model.embed(
        rows
          .stream()
          .map(r -> r.get("content").toString())
          .toList()
      );
      for (int i = 0; i < rows.size(); i++) {
        try {
          done += db.update(
            "UPDATE ai_chunks SET embedding=?,embedding_model=? WHERE id=? AND fingerprint=?",
            json.writeValueAsString(vectors.get(i)),
            model.embeddingIdentity(),
            rows.get(i).get("id"),
            rows.get(i).get("fingerprint")
          );
        } catch (java.io.IOException e) {
          throw new IllegalStateException(e);
        }
      }
      index.vectorsChanged();
    }
    return Map.of(
      "indexed",
      done,
      "remaining",
      db.queryForObject(
        "SELECT COUNT(*) FROM ai_chunks WHERE embedding IS NULL OR embedding_model<>?",
        Integer.class,
        model.embeddingIdentity()
      )
    );
  }
}
