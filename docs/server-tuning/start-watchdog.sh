#!/usr/bin/env bash
# FracturedSMP Production Auto-Restart Watchdog + Modern Java 21/25 Generational ZGC Flags
# - Uses Generational ZGC (-XX:+UseZGC -XX:+ZGenerational) to eliminate GC pause spikes during 40-player PvP fights.
# - Automatically restarts within 15 seconds if an unexpected crash kills the JVM (with crash-loop protection).

JAR_FILE="paper-1.21.11.jar"
RAM_GB="6G"   # Keep -Xms and -Xmx IDENTICAL! Adjust to match your host plan (e.g., 4G, 6G, 8G).
MAX_RAPID_CRASHES=5
CRASH_COUNT=0

# Generational ZGC Flags (Java 21+ / Java 25 Recommended)
JVM_FLAGS="-Xms${RAM_GB} -Xmx${RAM_GB} -XX:+UseZGC -XX:+ZGenerational -XX:+AlwaysPreTouch -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem"

# Optional Alternative — Aikar's G1GC Flags (if on low RAM <= 3GB):
# JVM_FLAGS="-Xms${RAM_GB} -Xmx${RAM_GB} -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1"

while true; do
  START_TS=$(date +%s)
  echo "[Watchdog] Starting FracturedSMP with ${RAM_GB} Generational ZGC..."
  java ${JVM_FLAGS} -jar "${JAR_FILE}" --nogui
  EXIT_CODE=$?
  END_TS=$(date +%s)
  UPTIME=$((END_TS - START_TS))

  if [ "${EXIT_CODE}" -eq 0 ]; then
    echo "[Watchdog] Clean shutdown/restart detected (exit 0). Rebooting in 10s (Ctrl+C to stop)..."
    CRASH_COUNT=0
    sleep 10
  else
    if [ "${UPTIME}" -lt 60 ]; then
      CRASH_COUNT=$((CRASH_COUNT + 1))
    else
      CRASH_COUNT=1
    fi
    echo "[Watchdog] Crash detected (exit ${EXIT_CODE}, uptime ${UPTIME}s, rapid crashes: ${CRASH_COUNT}/${MAX_RAPID_CRASHES})."
    if [ "${CRASH_COUNT}" -ge "${MAX_RAPID_CRASHES}" ]; then
      echo "[Watchdog] Too many rapid crashes — halting loop so you can inspect logs/latest.log!"
      exit 1
    fi
    echo "[Watchdog] Auto-restarting server in 15 seconds..."
    sleep 15
  fi
done
