package dev.interview.knowledge;

import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.interview.question.QuestionSearch;
import dev.interview.shared.OperationalMetrics;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** 知识库检索：维护内存快照并按 BM25 + 可选向量相似度打分。 */
@Component
class KnowledgeSearch {

  private record Entry(KnowledgeService.Source source, int length, double[] vector) {}

  private record Posting(int document, int count) {}

  private record Snapshot(
    long revision,
    String identity,
    List<Entry> entries,
    Map<String, List<Posting>> postings,
    double average
  ) {}

  private final JdbcTemplate db;
  private final ModelClient model;
  private final ObjectMapper json;
  private final KnowledgeIndex index;
  private final OperationalMetrics metrics;
  private Snapshot cached;

  @Value("${app.knowledge.max-chunks:10000}")
  int maxChunks = 10000;

  @Value("${app.knowledge.max-vector-bytes:134217728}")
  long maxVectorBytes = 134217728;

  KnowledgeSearch(
    JdbcTemplate db,
    ModelClient model,
    ObjectMapper json,
    KnowledgeIndex index,
    OperationalMetrics metrics
  ) {
    this.db = db;
    this.model = model;
    this.json = json;
    this.index = index;
    this.metrics = metrics;
  }

  @jakarta.annotation.PostConstruct
  void validateCapacity() {
    if (maxChunks < 1 || maxVectorBytes < 1) throw new IllegalArgumentException(
      "检索容量预算必须为正数"
    );
  }

  private synchronized Snapshot snapshot() {
    long revision = index.refresh(false);
    String identity = model.embeddingIdentity();
    if (cached != null && cached.revision() == revision && cached.identity().equals(identity)) {
      return cached;
    }
    long start = System.nanoTime();
    if (db.queryForObject("SELECT COUNT(*) FROM ai_chunks", Long.class) > maxChunks) {
      throw new ResponseStatusException(
        SERVICE_UNAVAILABLE,
        "知识分片超过检索容量预算，请管理员精简资料"
      );
    }
    var entries = new ArrayList<Entry>();
    var postings = new HashMap<String, List<Posting>>();
    long[] totalLength = { 0 };
    long[] vectorBytes = { 0 };
    db.query(
      connection -> {
        var statement = connection.prepareStatement(
          "SELECT id,source_key,title,question_id,chunk_no,content,embedding_model,embedding FROM ai_chunks ORDER BY id",
          java.sql.ResultSet.TYPE_FORWARD_ONLY,
          java.sql.ResultSet.CONCUR_READ_ONLY
        );
        statement.setFetchSize(
          connection.getMetaData().getDatabaseProductName().equals("MySQL")
            ? Integer.MIN_VALUE
            : 256
        );
        return statement;
      },
      row -> {
        var source = new KnowledgeService.Source(
          row.getLong("id"),
          row.getString("source_key"),
          row.getString("title"),
          row.getObject("question_id") == null ? null : row.getLong("question_id"),
          row.getInt("chunk_no"),
          row.getString("content"),
          0
        );
        var counts = KnowledgeText.tokens(
          QuestionSearch.text(source.title() + " " + source.content())
        );
        int length = counts.values().stream().mapToInt(Integer::intValue).sum(),
          document = entries.size();
        counts.forEach((term, count) ->
          postings.computeIfAbsent(term, k -> new ArrayList<>()).add(new Posting(document, count))
        );
        double[] vector = null;
        if (
          identity.equals(row.getString("embedding_model")) && row.getString("embedding") != null
        ) {
          try {
            String encoded = row.getString("embedding");
            if (vectorBytes[0] + encoded.length() * 2L + 8192L * 8 <= maxVectorBytes) {
              vector = json.readValue(encoded, double[].class);
              vectorBytes[0] += encoded.length() * 2L + vector.length * 8L;
            } else metrics.increment("knowledge.vectors.budgetSkipped");
          } catch (Exception ignored) {
            /* 损坏向量不禁用关键词检索。 */
          }
        }
        entries.add(new Entry(source, length, vector));
        totalLength[0] += length;
      }
    );
    cached = new Snapshot(
      revision,
      identity,
      List.copyOf(entries),
      postings,
      Math.max(1, (double) totalLength[0] / Math.max(1, entries.size()))
    );
    metrics.increment("knowledge.snapshot.rebuilds");
    metrics.add("knowledge.snapshot.duration.nanos", System.nanoTime() - start);
    return cached;
  }

  List<KnowledgeService.Source> search(String query, boolean semantic) {
    var snapshot = snapshot();
    var scores = new HashMap<Integer, Double>();
    for (String term : KnowledgeText.tokens(query).keySet()) {
      var matches = snapshot.postings().getOrDefault(term, List.of());
      double idf = Math.log(
        1 + (snapshot.entries().size() - matches.size() + .5) / (matches.size() + .5)
      );
      for (var posting : matches) {
        var entry = snapshot.entries().get(posting.document());
        double score =
          (idf * posting.count() * 2.2) /
          (posting.count() + 1.2 * (.25 + (.75 * entry.length()) / snapshot.average()));
        scores.merge(posting.document(), score, Double::sum);
      }
    }
    if (
      semantic &&
      model.ready() &&
      !model.embeddingModel.isBlank() &&
      snapshot
        .entries()
        .stream()
        .anyMatch(e -> e.vector() != null)
    ) {
      try {
        double[] vector = model.embed(List.of(query)).get(0);
        for (int i = 0; i < snapshot.entries().size(); i++) {
          var entry = snapshot.entries().get(i);
          if (entry.vector() != null) {
            double similarity = KnowledgeText.cosine(vector, entry.vector());
            if (similarity > .3) scores.merge(i, similarity * 8, Double::sum);
          }
        }
      } catch (ResponseStatusException ignored) {
        metrics.increment("knowledge.semantic.fallbacks");
      }
    }
    return scores
      .entrySet()
      .stream()
      .sorted(
        Map.Entry.<Integer, Double>comparingByValue().reversed().thenComparingInt(Map.Entry::getKey)
      )
      .limit(6)
      .map(score -> {
        var s = snapshot.entries().get(score.getKey()).source();
        return new KnowledgeService.Source(
          s.id(),
          s.key(),
          s.title(),
          s.questionId(),
          s.chunk(),
          s.content(),
          score.getValue()
        );
      })
      .toList();
  }
}
