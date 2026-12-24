package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.FamilyActivityType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 010 data-model §5: nhật ký hoạt động gia đình, chỉ ghi thêm. */
@Entity
@Table(name = "family_activities")
@Getter @Setter
@NoArgsConstructor
public class FamilyActivity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FamilyActivityType type;

    /** null = "Hệ thống". */
    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "target_user_id")
    private UUID targetUserId;

    @Column(name = "invitation_id")
    private UUID invitationId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> details = new HashMap<>();

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
}
