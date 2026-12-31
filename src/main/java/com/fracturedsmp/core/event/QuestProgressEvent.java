package com.fracturedsmp.core.event;

import java.util.UUID;

/** Published when a player completes a first-day quest action (sell, sethome, join clan). */
public record QuestProgressEvent(UUID player, String quest) {}
