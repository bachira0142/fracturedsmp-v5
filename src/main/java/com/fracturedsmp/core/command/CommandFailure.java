package com.fracturedsmp.core.command;

import net.kyori.adventure.text.Component;

/** Flow-control exception carrying a messages.yml key and placeholder pairs. */
public final class CommandFailure extends RuntimeException {
  private static final long serialVersionUID = 1L;
  private final String key;
  private final transient Object[] placeholders;

  public CommandFailure(String key, Object... placeholders) {
    super(key, null, false, false);
    this.key = key;
    this.placeholders = placeholders;
  }

  public CommandFailure(Component component) {
    super("component", null, false, false);
    this.key = null;
    this.placeholders = new Object[] {component};
  }

  public String key() {
    return key;
  }

  public Object[] placeholders() {
    return placeholders;
  }

  public Component component() {
    return key == null && placeholders.length > 0 && placeholders[0] instanceof Component component
        ? component
        : null;
  }
}
