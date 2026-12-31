package com.fracturedsmp.core.security;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/**
 * Drops the server's "issued server command" line for /login and /register. The server writes it
 * before plugins receive the command, so cancelling the event cannot hide it.
 */
public final class PasswordLogFilter extends AbstractFilter {
  private PasswordLogFilter() {}

  @Override
  public Result filter(LogEvent event) {
    if (event.getMessage() != null
        && CredentialLines.containsPassword(event.getMessage().getFormattedMessage())) {
      return Result.DENY;
    }
    return Result.NEUTRAL;
  }

  /** Installs the filter and returns the action that removes it again. */
  public static Runnable install() {
    LoggerConfig root = ((Logger) LogManager.getRootLogger()).get();
    PasswordLogFilter filter = new PasswordLogFilter();
    filter.start();
    root.addFilter(filter);
    return () -> root.removeFilter(filter);
  }
}
