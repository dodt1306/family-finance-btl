package com.familyfinance.repository;

import com.familyfinance.domain.entity.GmailSyncSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Thiết lập đồng bộ Gmail của gia đình (009 data-model §3). */
public interface GmailSyncSettingsRepo extends JpaRepository<GmailSyncSettings, UUID> {
}
