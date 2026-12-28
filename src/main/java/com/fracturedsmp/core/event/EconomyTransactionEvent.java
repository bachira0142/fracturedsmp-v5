package com.fracturedsmp.core.event;

import com.fracturedsmp.storage.LedgerService;
import java.util.UUID;

public record EconomyTransactionEvent(
    UUID correlationId,
    LedgerService.Currency currency,
    String type,
    UUID actor,
    UUID target,
    long amount,
    long balanceAfter,
    boolean credit) {}
