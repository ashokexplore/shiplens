package io.github.ashokexplore.shiplens.scanning.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Scanner settings.
 *
 * @param batchSize         commits stored per database transaction
 * @param releaseTagPattern regular expression; tags whose short name matches are release tags
 */
@ConfigurationProperties("shiplens.scan")
public record ScanProperties(
        @DefaultValue("500") int batchSize,
        @DefaultValue("^(v|V|release[-/_]?|rel[-/_]?)?\\d+(\\.\\d+)+([-.+_].*)?$") String releaseTagPattern) {

    public ScanProperties {
        if (batchSize < 1) {
            throw new IllegalArgumentException("shiplens.scan.batch-size must be at least 1");
        }
    }
}
