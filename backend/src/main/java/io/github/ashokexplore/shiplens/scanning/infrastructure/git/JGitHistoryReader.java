package io.github.ashokexplore.shiplens.scanning.infrastructure.git;

import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader;
import io.github.ashokexplore.shiplens.scanning.application.ScanFailedException;
import io.github.ashokexplore.shiplens.scanning.domain.ChangeType;
import io.github.ashokexplore.shiplens.scanning.domain.RefType;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.diff.Edit;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.patch.FileHeader;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevObject;
import org.eclipse.jgit.revwalk.RevTag;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.util.io.DisabledOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads Git history with JGit. Strictly read-only: no fetch, checkout or any write command is
 * ever issued, and nothing is read from the network.
 */
@Component
public class JGitHistoryReader implements GitHistoryReader {

    private static final Logger LOG = LoggerFactory.getLogger(JGitHistoryReader.class);

    @Override
    public GitHistory open(Path repositoryPath) {
        try {
            Repository repository = new FileRepositoryBuilder()
                    .setGitDir(repositoryPath.resolve(Constants.DOT_GIT).toFile())
                    .setMustExist(true)
                    .build();
            return new JGitHistory(repository);
        } catch (IOException e) {
            throw new ScanFailedException("The folder could not be opened as a Git repository.", e);
        }
    }

    private static final class JGitHistory implements GitHistory {

        private final Repository repository;

        private JGitHistory(Repository repository) {
            this.repository = repository;
        }

        @Override
        public String resolveBranchHead(String branchName) {
            try (RevWalk walk = new RevWalk(repository)) {
                Ref ref = repository.exactRef(Constants.R_HEADS + branchName);
                if (ref == null) {
                    // A clone often has only its default branch locally; others exist as origin/<name>.
                    ref = repository.exactRef(Constants.R_REMOTES + Constants.DEFAULT_REMOTE_NAME + "/" + branchName);
                }
                if (ref == null || ref.getObjectId() == null) {
                    throw new ScanFailedException("Branch '" + branchName + "' not found in repository.");
                }
                return walk.parseCommit(ref.getObjectId()).name();
            } catch (IOException e) {
                throw new ScanFailedException("Branch '" + branchName + "' could not be read.", e);
            }
        }

        @Override
        public boolean isAncestor(String ancestorSha, String descendantSha) {
            try (RevWalk walk = new RevWalk(repository)) {
                RevCommit ancestor = walk.parseCommit(ObjectId.fromString(ancestorSha));
                RevCommit descendant = walk.parseCommit(ObjectId.fromString(descendantSha));
                return walk.isMergedInto(ancestor, descendant);
            } catch (MissingObjectException | IncorrectObjectTypeException | IllegalArgumentException e) {
                return false;
            } catch (IOException e) {
                throw new ScanFailedException("Repository history could not be read.", e);
            }
        }

        @Override
        public void forEachCommit(String headSha, String excludedSha, Consumer<CommitData> consumer) {
            try (RevWalk walk = new RevWalk(repository);
                    DiffFormatter diff = new DiffFormatter(DisabledOutputStream.INSTANCE)) {
                diff.setRepository(repository);
                diff.setDetectRenames(true);
                walk.markStart(walk.parseCommit(ObjectId.fromString(headSha)));
                if (excludedSha != null) {
                    walk.markUninteresting(walk.parseCommit(ObjectId.fromString(excludedSha)));
                }
                for (RevCommit commit : walk) {
                    consumer.accept(toCommitData(walk, diff, commit));
                    commit.disposeBody();
                }
            } catch (IOException e) {
                throw new ScanFailedException("Repository history could not be read.", e);
            }
        }

        @Override
        public void forEachMainlineMerge(String headSha, String excludedSha, Consumer<MainlineMerge> consumer) {
            try (RevWalk walk = new RevWalk(repository)) {
                walk.setRetainBody(false);
                Set<ObjectId> unscanned = null;
                if (excludedSha != null) {
                    unscanned = new HashSet<>();
                    walk.markStart(walk.parseCommit(ObjectId.fromString(headSha)));
                    walk.markUninteresting(walk.parseCommit(ObjectId.fromString(excludedSha)));
                    for (RevCommit commit : walk) {
                        unscanned.add(commit.copy());
                    }
                    walk.reset();
                }
                RevCommit commit = walk.parseCommit(ObjectId.fromString(headSha));
                while (commit != null && (unscanned == null || unscanned.contains(commit))) {
                    walk.parseHeaders(commit);
                    if (commit.getParentCount() > 1) {
                        walk.reset();
                        for (int i = 1; i < commit.getParentCount(); i++) {
                            walk.markStart(walk.parseCommit(commit.getParent(i)));
                        }
                        walk.markUninteresting(walk.parseCommit(commit.getParent(0)));
                        List<String> broughtIn = new ArrayList<>();
                        for (RevCommit merged : walk) {
                            broughtIn.add(merged.name());
                        }
                        consumer.accept(new MainlineMerge(commit.name(), broughtIn));
                    }
                    commit = commit.getParentCount() == 0 ? null : commit.getParent(0);
                }
            } catch (IOException e) {
                throw new ScanFailedException("Repository history could not be read.", e);
            }
        }

        private static CommitData toCommitData(RevWalk walk, DiffFormatter diff, RevCommit commit)
                throws IOException {
            PersonIdent author = commit.getAuthorIdent();
            PersonIdent committer = commit.getCommitterIdent();
            return new CommitData(commit.name(), commit.getFullMessage(),
                    author.getName(), author.getEmailAddress(),
                    committer.getName(), committer.getEmailAddress(),
                    author.getWhenAsInstant(), committer.getWhenAsInstant(),
                    commit.getParentCount(), fileChanges(walk, diff, commit));
        }

        /**
         * Changes against the first parent (or against nothing for a root commit). Merge commits
         * report no file changes, as {@code git log --stat} does: their content was already
         * counted on the commits being merged, and counting it again would double every merge.
         */
        private static List<FileChangeData> fileChanges(RevWalk walk, DiffFormatter diff, RevCommit commit)
                throws IOException {
            if (commit.getParentCount() > 1) {
                return List.of();
            }
            RevCommit parent = null;
            if (commit.getParentCount() == 1) {
                parent = commit.getParent(0);
                walk.parseHeaders(parent);
            }
            List<DiffEntry> entries = diff.scan(parent == null ? null : parent.getTree(), commit.getTree());
            List<FileChangeData> files = new ArrayList<>(entries.size());
            for (DiffEntry entry : entries) {
                files.add(toFileChange(diff, entry, commit));
            }
            return files;
        }

        private static FileChangeData toFileChange(DiffFormatter diff, DiffEntry entry, RevCommit commit) {
            ChangeType type = switch (entry.getChangeType()) {
                case ADD -> ChangeType.ADDED;
                case MODIFY -> ChangeType.MODIFIED;
                case DELETE -> ChangeType.DELETED;
                case RENAME -> ChangeType.RENAMED;
                case COPY -> ChangeType.COPIED;
            };
            String path = type == ChangeType.DELETED ? entry.getOldPath() : entry.getNewPath();
            String previousPath = type == ChangeType.RENAMED || type == ChangeType.COPIED
                    ? entry.getOldPath() : null;
            int added = 0;
            int deleted = 0;
            boolean binary = false;
            try {
                FileHeader header = diff.toFileHeader(entry);
                binary = header.getPatchType() != FileHeader.PatchType.UNIFIED;
                for (Edit edit : header.toEditList()) {
                    added += edit.getLengthB();
                    deleted += edit.getLengthA();
                }
            } catch (IOException | RuntimeException e) {
                // One unreadable blob (for example in a shallow clone) must not lose the commit:
                // keep the file change, without line counts.
                LOG.warn("Line counts unavailable for one file in commit {}: {}", commit.name(),
                        e.getClass().getSimpleName());
            }
            return new FileChangeData(path, previousPath, type, added, deleted, binary);
        }

        @Override
        public List<RefData> refs() {
            List<RefData> result = new ArrayList<>();
            try (RevWalk walk = new RevWalk(repository)) {
                for (Ref ref : repository.getRefDatabase().getRefsByPrefix(Constants.R_HEADS)) {
                    addRef(walk, ref, RefType.BRANCH, Constants.R_HEADS, result);
                }
                for (Ref ref : repository.getRefDatabase().getRefsByPrefix(Constants.R_REMOTES)) {
                    if (!ref.isSymbolic()) {
                        addRef(walk, ref, RefType.BRANCH, Constants.R_REMOTES, result);
                    }
                }
                for (Ref ref : repository.getRefDatabase().getRefsByPrefix(Constants.R_TAGS)) {
                    addRef(walk, ref, RefType.TAG, Constants.R_TAGS, result);
                }
            } catch (IOException e) {
                throw new ScanFailedException("Branches and tags could not be read.", e);
            }
            return result;
        }

        private static void addRef(RevWalk walk, Ref ref, RefType type, String prefix, List<RefData> result)
                throws IOException {
            if (ref.getObjectId() == null) {
                return;
            }
            RevObject object = walk.parseAny(ref.getObjectId());
            Instant taggedAt = null;
            if (object instanceof RevTag tag && tag.getTaggerIdent() != null) {
                taggedAt = tag.getTaggerIdent().getWhenAsInstant();
            }
            RevObject target = walk.peel(object);
            if (!(target instanceof RevCommit commit)) {
                return; // tags pointing at a tree or blob carry no history
            }
            walk.parseHeaders(commit);
            if (type == RefType.TAG && taggedAt == null) {
                taggedAt = Instant.ofEpochSecond(commit.getCommitTime());
            }
            result.add(new RefData(type, ref.getName().substring(prefix.length()), commit.name(), taggedAt));
        }

        @Override
        public void close() {
            repository.close();
        }
    }
}
