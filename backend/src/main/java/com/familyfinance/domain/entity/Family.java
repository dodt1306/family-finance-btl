package com.familyfinance.domain.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

/** Gia đình. 010 data-model §2: thêm người tạo, chống tạo trùng bằng create_request_id. */
@Entity
@Table(name = "families")
@Data
public class Family {

    @Id
    @GeneratedValue
    private UUID id;

    private String name;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "create_request_id")
    private UUID createRequestId;

    @Column(name = "updated_at", insertable = false)
    private Instant updatedAt;
}
