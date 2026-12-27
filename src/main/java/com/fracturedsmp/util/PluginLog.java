package com.fracturedsmp.util;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Clear, consistent console output. Every line starts with a level tag so warnings and errors are
 * easy to find in the server console. Stack traces are printed only when debug is enabled.
 */
public final class PluginLog {
  private PluginLog() {}

  public static void info(Logger logger, String message) {
    logger.info("[OK] " + message);
  }

  public static void warn(Logger logger, String message) {
    logger.warning("[WARN] " + message);
  }

  public static void error(Logger logger, String message, Throwable error, boolean debug) {
    String detail =
        error == null || error.getMessage() == null ? "" : " (" + error.getMessage() + ")";
    logger.severe("[ERROR] " + message + detail);
    if (debug && error != null) {
      logger.log(Level.SEVERE, "[ERROR] Stack trace", error);
    } else if (error != null) {
      logger.severe("[ERROR] Set 'debug: true' in config.yml for the full stack trace.");
    }
  }

  public static void banner(Logger logger, String title) {
    logger.info("============================================================");
    logger.info("  " + title);
    logger.info("============================================================");
  }
}
