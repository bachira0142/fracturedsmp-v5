package com.fracturedsmp.core.command;

@FunctionalInterface
public interface CommandAction {
  void run(CommandContext context) throws Exception;
}
