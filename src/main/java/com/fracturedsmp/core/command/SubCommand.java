package com.fracturedsmp.core.command;

import java.util.List;

public record SubCommand(
    String name,
    String permission,
    boolean playerOnly,
    boolean allowFrozen,
    String usage,
    String descriptionKey,
    CommandAction action,
    CommandCompleter completer) {

  public static Builder builder(String name) {
    return new Builder(name);
  }

  public static final class Builder {
    private final String name;
    private String permission;
    private boolean playerOnly = true;
    private boolean allowFrozen;
    private String usage;
    private String descriptionKey;
    private CommandAction action;
    private CommandCompleter completer;

    private Builder(String name) {
      this.name = name;
      this.usage = name;
    }

    public Builder permission(String permission) {
      this.permission = permission;
      return this;
    }

    public Builder consoleAllowed() {
      this.playerOnly = false;
      return this;
    }

    public Builder allowFrozen() {
      this.allowFrozen = true;
      return this;
    }

    public Builder usage(String usage) {
      this.usage = usage;
      return this;
    }

    public Builder description(String descriptionKey) {
      this.descriptionKey = descriptionKey;
      return this;
    }

    public Builder action(CommandAction action) {
      this.action = action;
      return this;
    }

    public Builder completer(CommandCompleter completer) {
      this.completer = completer;
      return this;
    }

    public SubCommand build() {
      if (action == null) {
        throw new IllegalStateException("Subcommand " + name + " has no action");
      }
      return new SubCommand(
          name,
          permission,
          playerOnly,
          allowFrozen,
          usage == null ? name : usage,
          descriptionKey,
          action,
          completer == null ? (sender, args) -> List.of() : completer);
    }
  }
}
