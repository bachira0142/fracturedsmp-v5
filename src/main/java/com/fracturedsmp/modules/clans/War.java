package com.fracturedsmp.modules.clans;

final class War {
  final String clanA;
  final String clanB;
  int scoreA;
  int scoreB;
  final long startedAt;
  final long endsAt;

  War(String clanA, String clanB, int scoreA, int scoreB, long startedAt, long endsAt) {
    this.clanA = clanA;
    this.clanB = clanB;
    this.scoreA = scoreA;
    this.scoreB = scoreB;
    this.startedAt = startedAt;
    this.endsAt = endsAt;
  }

  boolean involves(String key) {
    return clanA.equals(key) || clanB.equals(key);
  }

  String opponentOf(String key) {
    return clanA.equals(key) ? clanB : clanA;
  }

  int scoreOf(String key) {
    return clanA.equals(key) ? scoreA : scoreB;
  }

  int scoreAgainst(String key) {
    return clanA.equals(key) ? scoreB : scoreA;
  }

  void addScore(String key) {
    if (clanA.equals(key)) {
      scoreA++;
    } else if (clanB.equals(key)) {
      scoreB++;
    }
  }
}
