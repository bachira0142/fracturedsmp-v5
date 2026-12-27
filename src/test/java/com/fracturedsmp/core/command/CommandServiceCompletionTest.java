package com.fracturedsmp.core.command;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CommandServiceCompletionTest {
  @Test
  void singleTokenSubcommandMatchesSecondArgumentPosition() {
    String[] tokens = {"rank"};
    assertTrue(CommandService.subcommandPrefixMatches(tokens, List.of("rank", "Steve", ""), 2));
    assertTrue(CommandService.subcommandPrefixMatches(tokens, List.of("rank", ""), 1));
    assertFalse(CommandService.subcommandPrefixMatches(tokens, List.of("join", "Steve", ""), 2));
  }

  @Test
  void multiTokenSubcommandMatchesPrefixAndArguments() {
    String[] tokens = {"war", "declare"};
    assertTrue(CommandService.subcommandPrefixMatches(tokens, List.of("war", "d"), 1));
    assertTrue(CommandService.subcommandPrefixMatches(tokens, List.of("war", "declare", ""), 2));
    assertFalse(CommandService.subcommandPrefixMatches(tokens, List.of("war", "status", ""), 2));
  }
}
