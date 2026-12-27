package com.fracturedsmp.storage;

/** Marker for the configured storage backend. */
public enum StorageType {
  SQLITE("sqlite"),
  MYSQL("mysql");

  private final String id;

  StorageType(String id) {
    this.id = id;
  }

  public String id() {
    return id;
  }

  public static StorageType fromString(String value) {
    if (value == null) {
      return SQLITE;
    }
    return switch (value.toLowerCase()) {
      case "mysql", "mariadb" -> MYSQL;
      default -> SQLITE;
    };
  }
}
