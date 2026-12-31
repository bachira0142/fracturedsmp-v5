package com.fracturedsmp.core.security;

import java.util.regex.Pattern;

/** Recognises server log lines that contain a typed password. */
public final class CredentialLines {
  private static final Pattern COMMAND_LINE =
      Pattern.compile(
          "issued server command: /(?:[a-z0-9_.-]+:)?(?:login|register)(?:\\s|$)",
          Pattern.CASE_INSENSITIVE);

  private CredentialLines() {}

  public static boolean containsPassword(String line) {
    return line != null && COMMAND_LINE.matcher(line).find();
  }
}
