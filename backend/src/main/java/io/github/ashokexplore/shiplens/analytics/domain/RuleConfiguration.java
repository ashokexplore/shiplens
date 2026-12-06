package io.github.ashokexplore.shiplens.analytics.domain;

import io.github.ashokexplore.shiplens.shared.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A user-maintainable keyword rule that maps repository activity to an effort category. */
@Entity
@Table(name = "rule_configuration")
@Getter
@Setter
@NoArgsConstructor
public class RuleConfiguration extends AuditableEntity {

    @NotBlank
    @Size(max = 200)
    @Column(nullable = false, unique = true, length = 200)
    private String name;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EffortCategory category;

    @NotEmpty
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> keywords = new ArrayList<>();

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MatchTarget matchTarget = MatchTarget.COMMIT_MESSAGE;

    /** Lower value is evaluated first; the first matching rule wins. */
    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private boolean enabled = true;

    /** Shipped with ShipLens (seeded by migration) rather than created by a user. */
    @Column(nullable = false)
    private boolean systemDefault;
}
