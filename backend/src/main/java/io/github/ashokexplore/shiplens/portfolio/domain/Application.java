package io.github.ashokexplore.shiplens.portfolio.domain;

import io.github.ashokexplore.shiplens.shared.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A business application (for example MDT) that owns one or more repositories. */
@Entity
@Table(name = "application")
@Getter
@Setter
@NoArgsConstructor
public class Application extends AuditableEntity {

    @NotBlank
    @Size(max = 50)
    @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]*", message = "must be letters, digits, '-' or '_'")
    @Column(nullable = false, unique = true, length = 50)
    private String appCode;

    @NotBlank
    @Size(max = 200)
    @Column(nullable = false, length = 200)
    private String name;

    @Size(max = 200)
    @Column(length = 200)
    private String businessArea;

    private String description;

    @Column(nullable = false)
    private boolean active = true;

    public Application(String appCode, String name, String businessArea) {
        setAppCode(appCode);
        this.name = name;
        this.businessArea = businessArea;
    }

    /** Application IDs are case-insensitive to users; stored upper-case. */
    public void setAppCode(String appCode) {
        this.appCode = appCode == null ? null : appCode.trim().toUpperCase(Locale.ROOT);
    }
}
