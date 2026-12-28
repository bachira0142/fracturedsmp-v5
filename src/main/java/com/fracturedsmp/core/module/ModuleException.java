package com.fracturedsmp.core.module;

/** Thrown when a module cannot enable because a required service or module is unavailable. */
public class ModuleException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  public ModuleException(String message) {
    super(message);
  }

  public ModuleException(String message, Throwable cause) {
    super(message, cause);
  }
}
