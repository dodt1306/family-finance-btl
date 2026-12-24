package com.familyfinance.domain.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.util.UUID;

/** Dòng ghi sổ theo tài khoản (amount có dấu) — chỉ đọc. */
@Entity
@Immutable
@Table(name = "ledger_lines")
@Getter
public class LedgerLine {

    @Id
    private UUID id;

    private UUID entryId;

    private UUID familyId;

    private UUID accountId;

    private String closingMonth;

    private Long amount;
}
