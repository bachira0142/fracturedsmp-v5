package com.fracturedsmp.core.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class LightBansMutesTest {
  private static final long NOW = 1_700_000_000_000L;

  private static final class FakeType {
    private final boolean blocksChat;

    FakeType(boolean blocksChat) {
      this.blocksChat = blocksChat;
    }

    public boolean blocksChat() {
      return blocksChat;
    }
  }

  private static final class FakePunishment {
    private final FakeType type;
    private final Instant expiresAt;

    FakePunishment(boolean blocksChat, Instant expiresAt) {
      this.type = new FakeType(blocksChat);
      this.expiresAt = expiresAt;
    }

    public FakeType type() {
      return type;
    }

    public boolean permanent() {
      return expiresAt == null;
    }

    public Instant expiresAt() {
      return expiresAt;
    }
  }

  @Test
  void chatBlockingMuteReportsWholeMinutesLeft() throws Exception {
    LightBansMutes.MuteState state =
        LightBansMutes.stateOf(new FakePunishment(true, Instant.ofEpochMilli(NOW + 90_000L)), NOW);
    assertTrue(state.muted());
    assertFalse(state.permanent());
    assertEquals(2L, state.minutesLeft());

    LightBansMutes.MuteState shortMute =
        LightBansMutes.stateOf(new FakePunishment(true, Instant.ofEpochMilli(NOW + 1_000L)), NOW);
    assertTrue(shortMute.muted());
    assertEquals(1L, shortMute.minutesLeft());
  }

  @Test
  void permanentMuteIsReportedAsPermanent() throws Exception {
    LightBansMutes.MuteState state = LightBansMutes.stateOf(new FakePunishment(true, null), NOW);
    assertTrue(state.muted());
    assertTrue(state.permanent());
  }

  @Test
  void nonChatPunishmentAndExpiredMuteAreIgnored() throws Exception {
    LightBansMutes.MuteState warn =
        LightBansMutes.stateOf(new FakePunishment(false, Instant.ofEpochMilli(NOW + 60_000L)), NOW);
    assertFalse(warn.muted());

    LightBansMutes.MuteState expired =
        LightBansMutes.stateOf(new FakePunishment(true, Instant.ofEpochMilli(NOW - 1_000L)), NOW);
    assertFalse(expired.muted());
  }
}
