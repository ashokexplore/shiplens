package io.github.ashokexplore.shiplens.analytics.persistence;

import io.github.ashokexplore.shiplens.analytics.domain.CommitClassifier.Classification;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Set-based reads and writes for engineering effort. Plain SQL rather than entities: these
 * statements touch every commit of a repository, where loading entities one by one would not
 * meet the 100,000-commit target.
 */
@Repository
public class EffortStore {

    /** A commit awaiting classification. */
    public record PendingCommit(long id, String subject, String message) {
    }

    /** One row of an effort breakdown. Category is null for commits not yet classified. */
    public record CategoryTotals(String category, long commits, long linesAdded, long linesDeleted) {
    }

    /** One classified commit with the evidence for its category. */
    public record ClassifiedCommit(long commitId, long repositoryId, String sha, String subject,
            String authorName, Instant committedAt, String category, String ruleName, String matchedKeyword) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public EffortStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Next page (by ascending id) of non-merge commits that have no classification yet. */
    public List<PendingCommit> findUnclassified(long repositoryId, long afterCommitId, int limit) {
        return jdbc.query("""
                select c.id, c.subject, c.message
                from git_commit c
                where c.repository_id = :repositoryId and c.merge_commit = false and c.id > :afterId
                  and not exists (select 1 from engineering_effort e where e.commit_id = c.id)
                order by c.id
                limit :limit""",
                new MapSqlParameterSource("repositoryId", repositoryId)
                        .addValue("afterId", afterCommitId).addValue("limit", limit),
                (rs, row) -> new PendingCommit(rs.getLong("id"), rs.getString("subject"), rs.getString("message")));
    }

    /** Changed file paths per commit, for file-path rules. */
    public Map<Long, List<String>> findFilePaths(List<Long> commitIds) {
        Map<Long, List<String>> paths = new HashMap<>();
        if (commitIds.isEmpty()) {
            return paths;
        }
        jdbc.query("select commit_id, file_path from commit_file where commit_id in (:ids)",
                new MapSqlParameterSource("ids", commitIds),
                rs -> {
                    paths.computeIfAbsent(rs.getLong("commit_id"), id -> new ArrayList<>())
                            .add(rs.getString("file_path"));
                });
        return paths;
    }

    public void insert(long repositoryId, Map<Long, Classification> classifications, Instant classifiedAt) {
        MapSqlParameterSource[] batch = classifications.entrySet().stream()
                .map(entry -> new MapSqlParameterSource("commitId", entry.getKey())
                        .addValue("repositoryId", repositoryId)
                        .addValue("category", entry.getValue().category().name())
                        .addValue("ruleId", entry.getValue().ruleId())
                        .addValue("keyword", entry.getValue().matchedKeyword())
                        .addValue("classifiedAt", Timestamp.from(classifiedAt)))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate("""
                insert into engineering_effort
                    (id, commit_id, repository_id, category, rule_id, matched_keyword, classified_at)
                values (nextval('shiplens_seq'), :commitId, :repositoryId, :category, :ruleId, :keyword, :classifiedAt)""",
                batch);
    }

    public int deleteForRepository(long repositoryId) {
        return jdbc.update("delete from engineering_effort where repository_id = :repositoryId",
                new MapSqlParameterSource("repositoryId", repositoryId));
    }

    /** Commits, lines added and lines deleted per category for non-merge commits in a period. */
    public List<CategoryTotals> totalsByCategory(long applicationId, Long repositoryId, Instant from,
            Instant toExclusive) {
        return jdbc.query("""
                select e.category, count(*) as commits,
                       coalesce(sum(c.lines_added), 0) as lines_added,
                       coalesce(sum(c.lines_deleted), 0) as lines_deleted
                from git_commit c
                join repository r on r.id = c.repository_id
                left join engineering_effort e on e.commit_id = c.id
                where r.application_id = :applicationId
                  and (cast(:repositoryId as bigint) is null or r.id = :repositoryId)
                  and c.merge_commit = false
                  and c.committed_at >= :from and c.committed_at < :to
                group by e.category""",
                scope(applicationId, repositoryId, from, toExclusive),
                (rs, row) -> new CategoryTotals(rs.getString("category"), rs.getLong("commits"),
                        rs.getLong("lines_added"), rs.getLong("lines_deleted")));
    }

    public long countMergeCommits(long applicationId, Long repositoryId, Instant from, Instant toExclusive) {
        Long count = jdbc.queryForObject("""
                select count(*) from git_commit c join repository r on r.id = c.repository_id
                where r.application_id = :applicationId
                  and (cast(:repositoryId as bigint) is null or r.id = :repositoryId)
                  and c.merge_commit = true
                  and c.committed_at >= :from and c.committed_at < :to""",
                scope(applicationId, repositoryId, from, toExclusive), Long.class);
        return count == null ? 0 : count;
    }

    /** Classified commits, newest first, optionally for one category. */
    public List<ClassifiedCommit> findClassified(long applicationId, Long repositoryId, String category,
            Instant from, Instant toExclusive, int limit, long offset) {
        return jdbc.query("""
                select c.id, c.repository_id, c.sha, c.subject, a.display_name, c.committed_at,
                       e.category, rc.name as rule_name, e.matched_keyword
                from git_commit c
                join repository r on r.id = c.repository_id
                join engineering_effort e on e.commit_id = c.id
                join contributor a on a.id = c.author_id
                left join rule_configuration rc on rc.id = e.rule_id
                where r.application_id = :applicationId
                  and (cast(:repositoryId as bigint) is null or r.id = :repositoryId)
                  and (cast(:category as varchar) is null or e.category = :category)
                  and c.committed_at >= :from and c.committed_at < :to
                order by c.committed_at desc, c.id desc
                limit :limit offset :offset""",
                scope(applicationId, repositoryId, from, toExclusive).addValue("category", category)
                        .addValue("limit", limit).addValue("offset", offset),
                (rs, row) -> new ClassifiedCommit(rs.getLong("id"), rs.getLong("repository_id"),
                        rs.getString("sha"), rs.getString("subject"), rs.getString("display_name"),
                        rs.getTimestamp("committed_at").toInstant(), rs.getString("category"),
                        rs.getString("rule_name"), rs.getString("matched_keyword")));
    }

    private static MapSqlParameterSource scope(long applicationId, Long repositoryId, Instant from,
            Instant toExclusive) {
        return new MapSqlParameterSource("applicationId", applicationId)
                .addValue("repositoryId", repositoryId, java.sql.Types.BIGINT)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toExclusive));
    }
}
