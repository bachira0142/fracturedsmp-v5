package com.fracturedsmp.core.role;

import java.util.Set;

public record RoleDefinition(
    Role role,
    String display,
    int priority,
    Set<String> permissions,
    String prefix,
    String suffix,
    String color) {
  public RoleDefinition {
    permissions = Set.copyOf(permissions);
  }

  public RoleDefinition(Role role, String display, int priority, Set<String> permissions) {
    this(role, display, priority, permissions, "", "", "");
  }
}
