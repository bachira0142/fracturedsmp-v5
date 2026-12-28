package com.fracturedsmp.core.module;

public interface Module {
  ModuleInfo info();

  void enable();

  void disable();

  default void reload() {}
}
