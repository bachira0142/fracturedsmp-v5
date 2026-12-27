package com.fracturedsmp.core.command;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CommandSpec {
  private final String name;
  private final String permission;
  private final String moduleId;
  private final boolean playerOnly;
  private final boolean allowFrozen;
  private final boolean fallbackToRoot;
  private final String usage;
  private final Map<String, SubCommand> subcommands;
  private final CommandAction rootAction;
  private final CommandCompleter completer;

  private CommandSpec(Builder builder) {
    this.name = builder.name;
    this.permission = builder.permission;
    this.moduleId = builder.moduleId;
    this.playerOnly = builder.playerOnly;
    this.allowFrozen = builder.allowFrozen;
    this.fallbackToRoot = builder.fallbackToRoot;
    this.usage = builder.usage == null ? builder.name : builder.usage;
    this.subcommands = Map.copyOf(builder.subcommands);
    this.rootAction = builder.rootAction;
    this.completer = builder.completer;
  }

  public static Builder builder(String name) {
    return new Builder(name);
  }

  public String name() {
    return name;
  }

  public String permission() {
    return permission;
  }

  public String moduleId() {
    return moduleId;
  }

  public boolean playerOnly() {
    return playerOnly;
  }

  public boolean allowFrozen() {
    return allowFrozen;
  }

  public boolean fallbackToRoot() {
    return fallbackToRoot;
  }

  public String usage() {
    return usage;
  }

  public Map<String, SubCommand> subcommands() {
    return subcommands;
  }

  public SubCommand subcommand(String name) {
    return subcommands.get(name.toLowerCase());
  }

  public CommandAction rootAction() {
    return rootAction;
  }

  public CommandCompleter completer() {
    return completer;
  }

  public List<SubCommand> visibleSubcommands(java.util.function.Predicate<String> permissionCheck) {
    return subcommands.values().stream()
        .filter(sub -> sub.permission() == null || permissionCheck.test(sub.permission()))
        .toList();
  }

  /** Returns a copy tagged with the owning module so the dispatcher can gate it. */
  public CommandSpec withModule(String moduleId) {
    Builder builder = new Builder(name);
    builder.permission = permission;
    builder.moduleId = moduleId;
    builder.playerOnly = playerOnly;
    builder.allowFrozen = allowFrozen;
    builder.fallbackToRoot = fallbackToRoot;
    builder.usage = usage;
    builder.subcommands.putAll(subcommands);
    builder.rootAction = rootAction;
    builder.completer = completer;
    return new CommandSpec(builder);
  }

  public static final class Builder {
    private final String name;
    private String permission;
    private String moduleId;
    private boolean playerOnly = true;
    private boolean allowFrozen;
    private boolean fallbackToRoot;
    private String usage;
    private final Map<String, SubCommand> subcommands = new LinkedHashMap<>();
    private CommandAction rootAction;
    private CommandCompleter completer;

    private Builder(String name) {
      this.name = name;
    }

    public Builder permission(String permission) {
      this.permission = permission;
      return this;
    }

    public Builder module(String moduleId) {
      this.moduleId = moduleId;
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

    public Builder fallbackToRoot() {
      this.fallbackToRoot = true;
      return this;
    }

    public Builder usage(String usage) {
      this.usage = usage;
      return this;
    }

    public Builder subcommand(SubCommand subCommand) {
      subcommands.put(subCommand.name().toLowerCase(), subCommand);
      return this;
    }

    public Builder root(CommandAction action) {
      this.rootAction = action;
      return this;
    }

    public Builder completer(CommandCompleter completer) {
      this.completer = completer;
      return this;
    }

    public CommandSpec build() {
      if (permission == null || permission.isBlank()) {
        throw new IllegalStateException("Command " + name + " must declare a central permission");
      }
      if (rootAction == null && subcommands.isEmpty()) {
        throw new IllegalStateException("Command " + name + " has no action");
      }
      return new CommandSpec(this);
    }
  }
}
