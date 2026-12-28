package com.fracturedsmp.util;

import java.util.List;
import java.util.Locale;

/** Pure chat moderation helpers: length limit, normalisation and repeat similarity. */
public final class ChatGuard {
  private ChatGuard() {}

  public static boolean tooLong(String message, int maxLength) {
    return message != null && maxLength > 0 && message.length() > maxLength;
  }

  public static String normalize(String message) {
    if (message == null) {
      return "";
    }
    return message.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
  }

  /** Similarity in the range 0.0 to 1.0 based on the Levenshtein distance. */
  public static double similarity(String left, String right) {
    String a = normalize(left);
    String b = normalize(right);
    if (a.equals(b)) {
      return 1.0;
    }
    int max = Math.max(a.length(), b.length());
    if (max == 0) {
      return 1.0;
    }
    return 1.0 - ((double) distance(a, b) / max);
  }

  public static boolean isRepeat(List<String> history, String message, double threshold) {
    if (history == null || message == null) {
      return false;
    }
    for (String previous : history) {
      if (similarity(previous, message) >= threshold) {
        return true;
      }
    }
    return false;
  }

  private static int distance(String a, String b) {
    int[] previous = new int[b.length() + 1];
    int[] current = new int[b.length() + 1];
    for (int j = 0; j <= b.length(); j++) {
      previous[j] = j;
    }
    for (int i = 1; i <= a.length(); i++) {
      current[0] = i;
      for (int j = 1; j <= b.length(); j++) {
        int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
        current[j] =
            Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
      }
      int[] swap = previous;
      previous = current;
      current = swap;
    }
    return previous[b.length()];
  }
}
