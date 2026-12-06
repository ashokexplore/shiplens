package io.github.ashokexplore.shiplens.scanning.application;

import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.portfolio.persistence.CodeRepositoryJpaRepository;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.CommitData;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.FileChangeData;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.MainlineMerge;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.RefData;
import io.github.ashokexplore.shiplens.scanning.domain.CommitFile;
import io.github.ashokexplore.shiplens.scanning.domain.Contributor;
import io.github.ashokexplore.shiplens.scanning.domain.GitCommit;
import io.github.ashokexplore.shiplens.scanning.domain.GitRef;
import io.github.ashokexplore.shiplens.scanning.domain.RefType;
import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.scanning.domain.ScanStatus;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.scanning.persistence.ContributorJpaRepository;
import io.github.ashokexplore.shiplens.scanning.persistence.GitCommitJpaRepository;
import io.github.ashokexplore.shiplens.scanning.persistence.GitRefJpaRepository;
import io.github.ashokexplore.shiplens.scanning.persistence.RepositoryScanJpaRepository;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database side of a scan. Each method is one short transaction, so a 100,000-commit scan
 * never holds a long transaction and progress survives a failure part-way through.
 */
@Component
public class ScanPersistence {

    static final String ENTITY_TYPE = "RepositoryScan";
    static final Set<ScanStatus> ACTIVE = Set.of(ScanStatus.QUEUED, ScanStatus.RUNNING);

    private static final int LANDING_CHUNK = 500;
    private static final int SUBJECT_MAX = 500;
    private static final int EMAIL_MAX = 320;
    private static final int NAME_MAX = 200;

    private final EntityManager entityManager;
    private final RepositoryScanJpaRepository scans;
    private final CodeRepositoryJpaRepository repositories;
    private final GitCommitJpaRepository commits;
    private final ContributorJpaRepository contributors;
    private final GitRefJpaRepository refs;
    private final AuditTrail auditTrail;

    public ScanPersistence(EntityManager entityManager, RepositoryScanJpaRepository scans,
            CodeRepositoryJpaRepository repositories, GitCommitJpaRepository commits,
            ContributorJpaRepository contributors, GitRefJpaRepository refs, AuditTrail auditTrail) {
        this.entityManager = entityManager;
        this.scans = scans;
        this.repositories = repositories;
        this.commits = commits;
        this.contributors = contributors;
        this.refs = refs;
        this.auditTrail = auditTrail;
    }

    /** What the runner needs to know about a scan, detached from the persistence context. */
    /** @param remoteUrl the link to fetch from before reading; null for a repository the user cloned */
    public record ScanJob(long scanId, long repositoryId, String localPath, String remoteUrl, String branchName,
            String baselineSha, ScanType scanType, String triggeredBy) {
    }

    public record BatchResult(int commits, int files) {
    }

    @Transactional
    public ScanJob start(long scanId) {
        RepositoryScan scan = scans.findById(scanId)
                .orElseThrow(() -> new IllegalStateException("Scan " + scanId + " does not exist"));
        scan.setStatus(ScanStatus.RUNNING);
        scan.setStartedAt(Instant.now());
        CodeRepository repository = scan.getRepository();
        return new ScanJob(scanId, repository.getId(), repository.getLocalPath(),
                repository.isRemote() ? repository.getRemoteUrl() : null, repository.getBranchName(), repository.getLastScannedCommitSha(), scan.getScanType(),
                scan.getTriggeredBy());
    }

    /** Full rescan: remove stored history and the baseline that pointed into it. */
    @Transactional
    public void clearHistory(long repositoryId) {
        commits.deleteByRepositoryId(repositoryId);
        repositories.clearScanBaseline(repositoryId);
    }

    /**
     * Stores one batch. Commits already present are skipped, which makes a scan repeatable: an
     * incremental scan that failed half-way can simply be run again.
     *
     * @param contributorIds cache of lower-cased email to contributor id, owned by the caller
     */
    @Transactional
    public BatchResult saveBatch(ScanJob job, List<CommitData> batch, Map<String, Long> contributorIds) {
        Set<String> existing = new HashSet<>(commits.findExistingShas(job.repositoryId(),
                batch.stream().map(CommitData::sha).toList()));
        CodeRepository repository = entityManager.getReference(CodeRepository.class, job.repositoryId());
        RepositoryScan scan = entityManager.getReference(RepositoryScan.class, job.scanId());
        int commitCount = 0;
        int fileCount = 0;
        for (CommitData data : batch) {
            if (existing.contains(data.sha())) {
                continue;
            }
            GitCommit commit = toCommit(data, repository, scan, contributorIds);
            entityManager.persist(commit);
            for (FileChangeData change : data.files()) {
                entityManager.persist(toCommitFile(change, commit, repository));
            }
            commitCount++;
            fileCount += data.files().size();
        }
        entityManager.flush();
        entityManager.clear();
        scans.addProgress(job.scanId(), commitCount, fileCount);
        return new BatchResult(commitCount, fileCount);
    }

    /** True when some stored commit has not yet been placed under the change that merged it. */
    @Transactional(readOnly = true)
    public boolean hasCommitsWithoutLanding(long repositoryId) {
        return commits.hasCommitsWithoutLanding(repositoryId);
    }

    /** Places the commits a mainline merge brought in under that merge. */
    @Transactional
    public void landUnder(long repositoryId, MainlineMerge merge) {
        List<String> shas = merge.broughtIn();
        for (int from = 0; from < shas.size(); from += LANDING_CHUNK) {
            commits.landUnder(repositoryId, merge.sha(),
                    shas.subList(from, Math.min(from + LANDING_CHUNK, shas.size())));
        }
    }

    /** Call after every merge was placed: what is left sits on the branch's own line. */
    @Transactional
    public void landRemainingOnMainline(long repositoryId) {
        commits.landRemainingOnMainline(repositoryId);
    }

    /** Makes the stored branches and tags match the repository: insert, update, remove. */
    @Transactional
    public void replaceRefs(ScanJob job, List<RefData> found, Pattern releaseTagPattern) {
        Map<String, GitRef> stored = new HashMap<>();
        for (GitRef ref : refs.findByRepositoryId(job.repositoryId())) {
            stored.put(ref.getRefType() + ":" + ref.getName(), ref);
        }
        CodeRepository repository = entityManager.getReference(CodeRepository.class, job.repositoryId());
        RepositoryScan scan = scans.getReferenceById(job.scanId());
        int branches = 0;
        int tags = 0;
        for (RefData data : found) {
            String name = truncate(data.name(), 500);
            GitRef ref = stored.remove(data.refType() + ":" + name);
            if (ref == null) {
                ref = new GitRef();
                ref.setRepository(repository);
                ref.setRefType(data.refType());
                ref.setName(name);
            }
            ref.setTargetSha(data.targetSha());
            ref.setTaggedAt(data.taggedAt());
            ref.setReleaseTag(data.refType() == RefType.TAG && releaseTagPattern.matcher(name).matches());
            ref.setLastSeenScan(scan);
            refs.save(ref);
            if (data.refType() == RefType.TAG) {
                tags++;
            } else {
                branches++;
            }
        }
        refs.deleteAll(stored.values());
        RepositoryScan managed = scans.findById(job.scanId()).orElseThrow();
        managed.setBranchesFound(branches);
        managed.setTagsFound(tags);
    }

    @Transactional
    public void complete(ScanJob job, String headSha, String baseSha) {
        RepositoryScan scan = scans.findById(job.scanId()).orElseThrow();
        Instant now = Instant.now();
        scan.setStatus(ScanStatus.COMPLETED);
        scan.setCompletedAt(now);
        scan.setHeadCommitSha(headSha);
        scan.setBaseCommitSha(baseSha);
        scans.saveAndFlush(scan);
        auditTrail.recordAs(job.triggeredBy(), "SCAN_COMPLETED", ENTITY_TYPE, job.scanId(),
                Map.of("repositoryId", job.repositoryId(), "scanType", job.scanType().name(),
                        "commitsScanned", scan.getCommitsScanned(), "filesScanned", scan.getFilesScanned(),
                        "headCommitSha", headSha));
        repositories.recordScanBaseline(job.repositoryId(), headSha, now);
    }

    @Transactional
    public void fail(long scanId, String userMessage) {
        scans.findById(scanId).ifPresent(scan -> {
            scan.setStatus(ScanStatus.FAILED);
            scan.setCompletedAt(Instant.now());
            scan.setErrorMessage(userMessage);
            auditTrail.recordAs(scan.getTriggeredBy(), "SCAN_FAILED", ENTITY_TYPE, scanId,
                    Map.of("reason", userMessage));
        });
    }

    /** Scans left queued or running by a previous process can never finish; close them out. */
    @Transactional
    public int failInterrupted() {
        List<RepositoryScan> interrupted = scans.findByStatusIn(ACTIVE);
        interrupted.forEach(scan -> fail(scan.getId(), "Interrupted because ShipLens was restarted."));
        return interrupted.size();
    }

    private GitCommit toCommit(CommitData data, CodeRepository repository, RepositoryScan scan,
            Map<String, Long> contributorIds) {
        String message = clean(data.message());
        int linesAdded = 0;
        int linesDeleted = 0;
        for (FileChangeData change : data.files()) {
            linesAdded += change.linesAdded();
            linesDeleted += change.linesDeleted();
        }
        GitCommit commit = new GitCommit();
        commit.setRepository(repository);
        commit.setScan(scan);
        commit.setSha(data.sha());
        commit.setSubject(subjectOf(message));
        commit.setMessage(message);
        commit.setAuthor(contributor(data.authorEmail(), data.authorName(), contributorIds));
        commit.setCommitter(contributor(data.committerEmail(), data.committerName(), contributorIds));
        commit.setAuthoredAt(data.authoredAt());
        commit.setCommittedAt(data.committedAt());
        commit.setParentCount(data.parentCount());
        commit.setMergeCommit(data.parentCount() > 1);
        commit.setFilesChanged(data.files().size());
        commit.setLinesAdded(linesAdded);
        commit.setLinesDeleted(linesDeleted);
        return commit;
    }

    private static CommitFile toCommitFile(FileChangeData change, GitCommit commit, CodeRepository repository) {
        String path = clean(change.path());
        int slash = path.lastIndexOf('/');
        CommitFile file = new CommitFile();
        file.setCommit(commit);
        file.setRepository(repository);
        file.setFilePath(path);
        file.setDirectoryPath(slash < 0 ? "" : path.substring(0, slash));
        file.setPreviousPath(change.previousPath() == null ? null : clean(change.previousPath()));
        file.setChangeType(change.changeType());
        file.setLinesAdded(change.linesAdded());
        file.setLinesDeleted(change.linesDeleted());
        file.setBinaryFile(change.binary());
        file.setCommittedAt(commit.getCommittedAt());
        return file;
    }

    private Contributor contributor(String rawEmail, String rawName, Map<String, Long> contributorIds) {
        String name = clean(rawName == null ? "" : rawName).strip();
        String email = clean(rawEmail == null ? "" : rawEmail).strip().toLowerCase(Locale.ROOT);
        if (email.isEmpty()) {
            // Git allows an empty email; keep such authors distinct by name.
            email = (name.isEmpty() ? "unknown" : name.toLowerCase(Locale.ROOT).replaceAll("\\s+", "."))
                    + "@no-email.invalid";
        }
        String key = truncate(email, EMAIL_MAX);
        String displayName = truncate(name.isEmpty() ? key : name, NAME_MAX);
        Long id = contributorIds.computeIfAbsent(key, k -> contributors.findByEmail(k)
                .orElseGet(() -> contributors.save(new Contributor(k, displayName)))
                .getId());
        return entityManager.getReference(Contributor.class, id);
    }

    private static String subjectOf(String message) {
        String firstLine = message.lines().findFirst().orElse("").strip();
        return firstLine.isEmpty() ? "(no commit message)" : truncate(firstLine, SUBJECT_MAX);
    }

    /** PostgreSQL text cannot hold a NUL character, which Git happily stores. */
    private static String clean(String value) {
        return value.indexOf('\u0000') < 0 ? value : value.replace("\u0000", "");
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
