package io.github.ashokexplore.shiplens.portfolio.application;

import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where registered repositories may live.
 *
 * @param allowedRoots folders that may contain local repositories; empty means any local folder
 * @param remoteHosts  hosts a repository may be fetched from by its link; empty means none
 * @param cacheDir     folder where ShipLens keeps the history it fetches from those hosts
 */
@ConfigurationProperties("shiplens.repositories")
public record RepositoryAccessProperties(List<String> allowedRoots, List<String> remoteHosts, String cacheDir) {

    public RepositoryAccessProperties {
        allowedRoots = clean(allowedRoots);
        remoteHosts = clean(remoteHosts);
        cacheDir = cacheDir == null || cacheDir.isBlank()
                ? Path.of(System.getProperty("user.home"), ".shiplens", "repositories").toString()
                : cacheDir.strip();
    }

    private static List<String> clean(List<String> values) {
        return values == null ? List.of() : values.stream().filter(value -> value != null && !value.isBlank()).toList();
    }
}
