package io.github.ashokexplore.shiplens.scanning.domain;

import io.github.ashokexplore.shiplens.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Locale;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A commit author/committer, identified across all repositories by lower-cased email. */
@Entity
@Table(name = "contributor")
@Getter
@Setter
@NoArgsConstructor
public class Contributor extends BaseEntity {

    @Column(nullable = false, unique = true, length = 320)
    private String email;

    @Column(nullable = false, length = 200)
    private String displayName;

    public Contributor(String email, String displayName) {
        setEmail(email);
        this.displayName = displayName;
    }

    public void setEmail(String email) {
        this.email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
