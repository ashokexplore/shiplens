package io.github.ashokexplore.shiplens.analytics.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Change-activity roll-ups over {@code commit_file} for one repository and period, grouped by
 * file, folder or component. All three share one definition of the underlying figures:
 *
 * <ul>
 *   <li>modifications: file changes (one per file per commit; merge commits carry none)</li>
 *   <li>rework: a change to a file made within N days of the previous change to that same file</li>
 *   <li>active months: distinct calendar months (UTC) with at least one change</li>
 * </ul>
 */
@Repository
public class HotspotStore {

    /** Activity for one file, folder or component. componentId is set only for component rows. */
    public record Activity(String target, Long componentId, int modifications, int contributors,
            long linesAdded, long linesDeleted, int rework, int activeMonths) {
    }

    private static final String CHANGES = """
            with changes as (
                select f.file_path, f.directory_path, f.lines_added, f.lines_deleted, f.committed_at,
                       f.change_type, c.author_id,
                       lag(f.committed_at) over (partition by f.file_path order by f.committed_at, f.id) as previous_at
                from commit_file f
                join git_commit c on c.id = f.commit_id
                where f.repository_id = :repositoryId
                  and f.committed_at >= :from and f.committed_at < :to
            )
            """;

    private static final String FIGURES = """
                   count(*) as modifications,
                   count(distinct ch.author_id) as contributors,
                   coalesce(sum(ch.lines_added), 0) as lines_added,
                   coalesce(sum(ch.lines_deleted), 0) as lines_deleted,
                   count(*) filter (where ch.previous_at is not null
                       and ch.committed_at - ch.previous_at <= make_interval(days => :reworkDays)) as rework,
                   count(distinct date_trunc('month', ch.committed_at at time zone 'UTC')) as active_months
            """;

    /** Files; a file whose latest change in the period deleted it is left out. */
    private static final String BY_FILE = CHANGES + "select ch.file_path as target, null::bigint as component_id,\n"
            + FIGURES + """
            from changes ch
            group by ch.file_path
            having (array_agg(ch.change_type order by ch.committed_at desc))[1] <> 'DELETED'
            """;

    private static final String BY_FOLDER = CHANGES
            + "select ch.directory_path as target, null::bigint as component_id,\n" + FIGURES + """
            from changes ch
            group by ch.directory_path
            """;

    /** Each file counts toward the active component with the longest matching path. */
    private static final String BY_COMPONENT = CHANGES + "select k.path as target, k.id as component_id,\n"
            + FIGURES + """
            from changes ch
            join lateral (
                select c2.id, c2.path from component c2
                where c2.repository_id = :repositoryId and c2.active
                  and (ch.file_path = c2.path or starts_with(ch.file_path, c2.path || '/'))
                order by length(c2.path) desc
                limit 1
            ) k on true
            group by k.id, k.path
            """;

    private static final RowMapper<Activity> MAPPER = (rs, row) -> new Activity(rs.getString("target"),
            (Long) rs.getObject("component_id"), rs.getInt("modifications"), rs.getInt("contributors"),
            rs.getLong("lines_added"), rs.getLong("lines_deleted"), rs.getInt("rework"),
            rs.getInt("active_months"));

    private final NamedParameterJdbcTemplate jdbc;

    public HotspotStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Activity> byFile(long repositoryId, Instant from, Instant toExclusive, int reworkDays) {
        return jdbc.query(BY_FILE, parameters(repositoryId, from, toExclusive, reworkDays), MAPPER);
    }

    public List<Activity> byFolder(long repositoryId, Instant from, Instant toExclusive, int reworkDays) {
        return jdbc.query(BY_FOLDER, parameters(repositoryId, from, toExclusive, reworkDays), MAPPER);
    }

    public List<Activity> byComponent(long repositoryId, Instant from, Instant toExclusive, int reworkDays) {
        return jdbc.query(BY_COMPONENT, parameters(repositoryId, from, toExclusive, reworkDays), MAPPER);
    }

    /** First path segment of every folder that has ever held a changed file. */
    public List<String> topLevelFolders(long repositoryId) {
        return jdbc.queryForList("""
                select distinct split_part(directory_path, '/', 1)
                from commit_file
                where repository_id = :repositoryId and directory_path <> ''
                order by 1""", new MapSqlParameterSource("repositoryId", repositoryId), String.class);
    }

    private static MapSqlParameterSource parameters(long repositoryId, Instant from, Instant toExclusive,
            int reworkDays) {
        return new MapSqlParameterSource("repositoryId", repositoryId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toExclusive))
                .addValue("reworkDays", reworkDays);
    }
}
