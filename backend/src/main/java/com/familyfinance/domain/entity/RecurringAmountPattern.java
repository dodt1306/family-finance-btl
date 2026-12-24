package com.familyfinance.domain.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.util.UUID;

/** Số tiền tại một vị trí trong chu kỳ của khoản định kỳ kiểu CYCLIC. */
@Entity
@Table(name = "recurring_amount_patterns")
@Data
public class RecurringAmountPattern {

    @Id
    private UUID id;

    private UUID recurringItemId;
    private int cycleIndex; // 1..N
    private long amount;
}