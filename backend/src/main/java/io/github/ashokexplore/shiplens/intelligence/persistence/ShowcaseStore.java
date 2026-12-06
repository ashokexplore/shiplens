package io.github.ashokexplore.shiplens.intelligence.persistence;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Set-based reads for the delivery showcase: the changes merged into the main branch in a period
 * or in one release. Read-only; everything comes from scanned history and its classifications.
 *
 * <p>A change is one commit on the scanned branch's own line: a merge (with the branch commits it
 * brought in), a squash merge, or a commit made directly on the branch. It is dated when it
 * reached the branch, and the commits made on the way are never counted on their own. A commit
 * scanned before this was recorded counts as its own change until its repository is scanned again.
 */
@Repository
public class ShowcaseStore {

    /**
     * Which changes to read.
     *
     * @param repositoryId null for every repository of the application
     * @param after        changes merged after this instant; null for no lower bound
     * @param upTo         changes merged up to and including this instant
     */
    public record Scope(long applicationId, Long repositoryId, Instant after, Instant upTo) {
    }

    public record ReleaseTag(long repositoryId, String name, Instant releasedAt) {
    }

    /**
     * @param category the effort category most of the change's commits were classified as; null
     *                 when none was classified
     * @param message  the full message of the commit that reached the main branch
     */
    public record Change(long id, long repositoryId, String sha, String category, String subject, String message,
            boolean merge, Instant mergedAt) {
    }

    /** One commit that carries a change's work. */
    public record Work(long changeId, String subject, String category, String author, long linesAdded,
            long linesDeleted) {
    }

    /**
     * The files one change touched in one part of the application.
     *
     * @param area the user-defined component the files belong to, else the folder they are in
     *             (folder-derived components only repeat a top-level folder name); null for files
     *             at the top of the repository
     */
    public record AreaTouch(long changeId, String area, long files) {
    }

    public record Tag(long repositoryId, String sha, String name) {
    }

    public record Stats(long changes, long contributors, long linesChanged) {
    }

    public record RepositoryFacts(long repositoryId, long changes, long contributors, Instant firstCommitAt,
            long releases) {
    }

    /** c is a commit that carries work; m is the change that brought it onto the main branch. */
    private static final String WORK_IN_SCOPE = """
            from git_commit c
            join repository r on r.id = c.repository_id
            join git_commit m on m.id = coalesce(c.landed_by_id, c.id)
            left join engineering_effort e on e.commit_id = c.id
            where r.application_id = :applicationId and r.active
              and (cast(:repositoryId as bigint) is null or r.id = :repositoryId)
              and c.merge_commit = false
              and (cast(:after as timestamptz) is null or m.committed_at > :after)
              and m.committed_at <= :upTo
            """;

    /** The commits (c) that carry the work of the changes in :changeIds. */
    private static final String WORK_OF_CHANGES = """
            (c.landed_by_id in (:changeIds) or (c.landed_by_id is null and c.id in (:changeIds)))
              and c.merge_commit = false
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ShowcaseStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Every release tag of the application, oldest first within each repository. */
    public List<ReleaseTag> releaseTags(long applicationId, Long repositoryId) {
        return jdbc.query("""
                select g.repository_id, g.name, g.tagged_at
                from git_ref g
                join repository r on r.id = g.repository_id
                where r.application_id = :applicationId and r.active
                  and (cast(:repositoryId as bigint) is null or r.id = :repositoryId)
                  and g.ref_type = 'TAG' and g.release_tag and g.tagged_at is not null
                order by g.repository_id, g.tagged_at, g.name""",
                new MapSqlParameterSource("applicationId", applicationId)
                        .addValue("repositoryId", repositoryId, Types.BIGINT),
                (rs, row) -> new ReleaseTag(rs.getLong("repository_id"), rs.getString("name"),
                        rs.getTimestamp("tagged_at").toInstant()));
    }

    /**
     * The changes merged in scope, newest first, each with the category most of its commits fall
     * in (on a tie the first of feature, security, performance, bug fix, refactoring, technical
     * debt, infrastructure, testing, documentation: a feature merged with its tests is a feature).
     */
    public List<Change> changes(Scope scope) {
        return jdbc.query("""
                select id, repository_id, sha, committed_at, subject, message, merge_commit, category from (
                    select m.id, m.repository_id, m.sha, m.committed_at, m.subject, m.merge_commit, e.category,
                           m.message,
                           row_number() over (partition by m.id order by (e.category is null), count(*) desc,
                               case e.category when 'FEATURE' then 1 when 'SECURITY' then 2
                                   when 'PERFORMANCE' then 3 when 'BUG_FIX' then 4 when 'REFACTORING' then 5
                                   when 'TECHNICAL_DEBT' then 6 when 'INFRASTRUCTURE' then 7
                                   when 'TESTING' then 8 when 'DOCUMENTATION' then 9 else 10 end) as rn
                """ + WORK_IN_SCOPE + """
                    group by m.id, e.category
                ) ranked where rn = 1 order by committed_at desc, id desc""", parameters(scope),
                (rs, row) -> new Change(rs.getLong("id"), rs.getLong("repository_id"), rs.getString("sha"),
                        rs.getString("category"), rs.getString("subject"), rs.getString("message"),
                        rs.getBoolean("merge_commit"), rs.getTimestamp("committed_at").toInstant()));
    }

    /** The commits that carry the work of the given changes, oldest first. */
    public List<Work> work(Collection<Long> changeIds) {
        if (changeIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select coalesce(c.landed_by_id, c.id) as change_id, c.subject, e.category, a.display_name,
                       c.lines_added, c.lines_deleted
                from git_commit c
                join contributor a on a.id = c.author_id
                left join engineering_effort e on e.commit_id = c.id
                where """ + WORK_OF_CHANGES + """
                order by c.committed_at, c.id""", new MapSqlParameterSource("changeIds", changeIds),
                (rs, row) -> new Work(rs.getLong("change_id"), rs.getString("subject"), rs.getString("category"),
                        rs.getString("display_name"), rs.getLong("lines_added"), rs.getLong("lines_deleted")));
    }

    /** Where in the application the given changes landed, most files first within each change. */
    public List<AreaTouch> areas(Collection<Long> changeIds) {
        if (changeIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select change_id, area, count(distinct file_path) as files from (
                    select coalesce(c.landed_by_id, c.id) as change_id, f.file_path,
                           coalesce(k.name,
                               nullif(nullif(regexp_replace(f.directory_path, '^.*/', ''), ''), '.')) as area
                    from commit_file f
                    join git_commit c on c.id = f.commit_id
                    left join lateral (
                        select c2.name from component c2
                        where c2.repository_id = f.repository_id and c2.active and c2.source = 'MANUAL'
                          and (f.file_path = c2.path or starts_with(f.file_path, c2.path || '/'))
                        order by length(c2.path) desc
                        limit 1
                    ) k on true
                    where""" + WORK_OF_CHANGES + """
                ) touched
                group by change_id, area
                order by change_id, files desc, area""", new MapSqlParameterSource("changeIds", changeIds),
                (rs, row) -> new AreaTouch(rs.getLong("change_id"), rs.getString("area"), rs.getLong("files")));
    }

    /** Every tag of the application, by the commit it points at. */
    public List<Tag> tags(long applicationId) {
        return jdbc.query("""
                select g.repository_id, g.target_sha, g.name
                from git_ref g
                join repository r on r.id = g.repository_id
                where r.application_id = :applicationId and r.active and g.ref_type = 'TAG'
                order by g.name""", new MapSqlParameterSource("applicationId", applicationId),
                (rs, row) -> new Tag(rs.getLong("repository_id"), rs.getString("target_sha"), rs.getString("name")));
    }

    /** How many changes were merged, by how many people, and the lines of code they carried. */
    public Stats stats(Scope scope) {
        return jdbc.queryForObject("""
                select count(distinct m.id) as changes, count(distinct c.author_id) as contributors,
                       coalesce(sum(c.lines_added + c.lines_deleted), 0) as lines_changed
                """ + WORK_IN_SCOPE, parameters(scope),
                (rs, row) -> new Stats(rs.getLong("changes"), rs.getLong("contributors"),
                        rs.getLong("lines_changed")));
    }

    /** All-time facts for each repository of the application. */
    public List<RepositoryFacts> repositoryFacts(long applicationId) {
        return jdbc.query("""
                select r.id,
                       count(distinct coalesce(c.landed_by_id, c.id)) filter (where not c.merge_commit) as changes,
                       count(distinct c.author_id) filter (where not c.merge_commit) as contributors,
                       min(c.committed_at) as first_commit_at,
                       (select count(*) from git_ref g
                         where g.repository_id = r.id and g.ref_type = 'TAG' and g.release_tag) as releases
                from repository r
                left join git_commit c on c.repository_id = r.id
                where r.application_id = :applicationId and r.active
                group by r.id""",
                new MapSqlParameterSource("applicationId", applicationId),
                (rs, row) -> {
                    Timestamp first = rs.getTimestamp("first_commit_at");
                    return new RepositoryFacts(rs.getLong("id"), rs.getLong("changes"), rs.getLong("contributors"),
                            first == null ? null : first.toInstant(), rs.getLong("releases"));
                });
    }

    private static MapSqlParameterSource parameters(Scope scope) {
        return new MapSqlParameterSource("applicationId", scope.applicationId())
                .addValue("repositoryId", scope.repositoryId(), Types.BIGINT)
                .addValue("after", scope.after() == null ? null : Timestamp.from(scope.after()), Types.TIMESTAMP)
                .addValue("upTo", Timestamp.from(scope.upTo()));
    }
}
