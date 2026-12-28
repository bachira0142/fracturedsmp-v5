package com.fracturedsmp.modules.clans;

import com.fracturedsmp.modules.clans.ClanModule.ClanRank;

/** Pure combat rules for clan ranks, global PvP, clan wars and the leader totem. */
public final class ClanCombatRules {
  public record Decision(boolean allowed, String messageKey) {
    public static Decision allow() {
      return new Decision(true, null);
    }

    public static Decision deny(String messageKey) {
      return new Decision(false, messageKey);
    }
  }

  private ClanCombatRules() {}

  /**
   * Decides whether one player may damage another player.
   *
   * @param globalPvp configured global PvP state
   * @param attackerClan true when the attacker is in a clan
   * @param victimClan true when the victim is in a clan
   * @param sameClan true when both players are in the same clan
   * @param attackerRank rank of the attacker (null when not in a clan)
   * @param victimRank rank of the victim (null when not in a clan)
   * @param warActive true when the two clans are in an active war
   * @param requireWarForClanCombat configured combat.require-war-for-clan-combat
   * @param leaderVulnerable true when the victim is a clan leader whose totem is spent
   */
  public static Decision decide(
      boolean globalPvp,
      boolean attackerClan,
      boolean victimClan,
      boolean sameClan,
      ClanRank attackerRank,
      ClanRank victimRank,
      boolean warActive,
      boolean requireWarForClanCombat,
      boolean leaderVulnerable) {
    if (!globalPvp) {
      return Decision.deny("combat.pvp-blocked");
    }
    if (!attackerClan || !victimClan) {
      return Decision.allow();
    }
    if (victimRank == ClanRank.LEADER) {
      if (sameClan) {
        if (leaderVulnerable
            && (attackerRank == ClanRank.COMMANDER || attackerRank == ClanRank.SOLDIER)) {
          return Decision.allow();
        }
        return Decision.deny("clan.combat-cannot-hit-leader");
      }
      // Enemy clan leaders follow the normal clan combat rules below.
    }
    if (sameClan && attackerRank == ClanRank.SOLDIER && victimRank == ClanRank.CIVILIAN) {
      return Decision.deny("clan.combat-cannot-hit-civilian");
    }
    if (sameClan) {
      boolean military =
          (attackerRank == ClanRank.SOLDIER || attackerRank == ClanRank.COMMANDER)
              && (victimRank == ClanRank.SOLDIER || victimRank == ClanRank.COMMANDER);
      if (military) {
        return Decision.allow();
      }
      return Decision.deny("clan.combat-same-clan");
    }
    if (attackerRank == ClanRank.CIVILIAN) {
      return Decision.deny("clan.combat-cannot-hit-civilian");
    }
    // Clan leaders may fight any member of another clan (including its leader)
    // without declaring a full clan war.
    if (attackerRank == ClanRank.LEADER) {
      return Decision.allow();
    }
    if (requireWarForClanCombat && !warActive) {
      return Decision.deny("clan.combat-war-required");
    }
    return Decision.allow();
  }
}
