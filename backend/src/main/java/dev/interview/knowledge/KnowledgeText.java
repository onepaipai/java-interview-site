package dev.interview.knowledge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;

/** 知识库文本处理：分块、摘要、分词与相似度，均为无状态纯函数。 */
final class KnowledgeText {

  private static final Pattern WORDS = Pattern.compile("[a-z0-9_]+|[\\p{IsHan}]+");

  private KnowledgeText() {}

  static List<String> split(String text) {
    var chunks = new ArrayList<String>();
    for (int start = 0; start < text.length(); ) {
      int end = Math.min(start + 1000, text.length());
      if (end < text.length()) {
        int line = text.lastIndexOf('\n', end);
        if (line > start + 650) end = line;
      }
      chunks.add(text.substring(start, end));
      if (end == text.length()) break;
      start = Math.max(start + 1, end - 120);
    }
    return chunks;
  }

  static String digest(String text) {
    try {
      return HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))
      );
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  static Map<String, Integer> tokens(String input) {
    var result = new HashMap<String, Integer>();
    var matcher = WORDS.matcher(input.toLowerCase(Locale.ROOT));
    while (matcher.find()) {
      String word = matcher.group();
      if (word.charAt(0) < 128 || word.length() == 1) result.merge(word, 1, Integer::sum);
      else for (int i = 0; i < word.length() - 1; i++) result.merge(
        word.substring(i, i + 2),
        1,
        Integer::sum
      );
    }
    return result;
  }

  static double cosine(double[] a, double[] b) {
    if (a.length != b.length) return 0;
    double dot = 0,
      x = 0,
      y = 0;
    for (int i = 0; i < a.length; i++) {
      dot += a[i] * b[i];
      x += a[i] * a[i];
      y += b[i] * b[i];
    }
    return x == 0 || y == 0 ? 0 : dot / Math.sqrt(x * y);
  }
}
