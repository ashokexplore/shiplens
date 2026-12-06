package io.github.ashokexplore.shiplens.portfolio.persistence;

import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Deletes an application with everything stored for it: its repositories, their scanned history
 * and the analysis derived from it. Set-based SQL in dependency order, because one application
 * can own hundreds of thousands of rows. Contributors and rules are shared between applications
 * and are left alone; the audit trail is never deleted.
 */
@Repository
public class ApplicationPurge {

    private static final String REPOSITORIES = "(select id from repository where application_id = :applicationId)";

    /** Children first; every statement takes only {@code :applicationId}. */
    private static final List<String> STATEMENTS = List.of(
            "delete from hotspot where repository_id in " + REPOSITORIES,
            "delete from component where repository_id in " + REPOSITORIES,
            "delete from engineering_effort where repository_id in " + REPOSITORIES,
            "delete from commit_file where repository_id in " + REPOSITORIES,
            "delete from git_commit where repository_id in " + REPOSITORIES,
            "delete from git_ref where repository_id in " + REPOSITORIES,
            "delete from repository_scan where repository_id in " + REPOSITORIES,
            "delete from repository where application_id = :applicationId",
            "delete from application where id = :applicationId");

    private final NamedParameterJdbcTemplate jdbc;

    public ApplicationPurge(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Whether a scan of one of the application's repositories is waiting or running. */
    public boolean scanInProgress(long applicationId) {
        Integer scans = jdbc.queryForObject("select count(*) from repository_scan where status in ('QUEUED', 'RUNNING')"
                + " and repository_id in " + REPOSITORIES, parameters(applicationId), Integer.class);
        return scans != null && scans > 0;
    }

    /** The folders holding history fetched for the application's repositories registered by link. */
    public List<String> fetchedHistoryFolders(long applicationId) {
        return jdbc.queryForList("select local_path from repository where application_id = :applicationId"
                + " and remote", parameters(applicationId), String.class);
    }

    public void purge(long applicationId) {
        MapSqlParameterSource parameters = parameters(applicationId);
        STATEMENTS.forEach(statement -> jdbc.update(statement, parameters));
    }

    private static MapSqlParameterSource parameters(long applicationId) {
        return new MapSqlParameterSource("applicationId", applicationId);
    }
}
