package com.fracturedsmp.modules.clans;

public record WarEntry(
    boolean pending,
    String clanA,
    String clanB,
    String leaderA,
    String leaderB,
    int scoreA,
    int scoreB,
    long endsAt,
    String attackerKey,
    String defenderKey) {}
