package io.github.ashokexplore.shiplens.scanning.application;

import io.github.ashokexplore.shiplens.scanning.domain.ChangeType;
import io.github.ashokexplore.shiplens.scanning.domain.RefType;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

/**
 * Port through which the scanner reads Git history. The only implementation uses JGit; keeping
 * the port free of JGit types confines that library to {@code scanning.infrastructure}.
 */
public interface GitHistoryReader {

    /** Opens a repository read-only. The caller must close the returned history. */
    GitHistory open(Path repositoryPath);

    /** An open repository. */
    interface GitHistory extends AutoCloseable {

        /** @return SHA of the commit the branch points at; fails the scan when the branch is missing */
        String resolveBranchHead(String branchName);

        /** @return true when {@code ancestorSha} exists and is reachable from {@code descendantSha} */
        boolean isAncestor(String ancestorSha, String descendantSha);

        /**
         * Streams every commit reachable from {@code headSha} but not from {@code excludedSha}
         * (null for the whole history), newest first, one at a time so memory stays flat.
         */
        void forEachCommit(String headSha, String excludedSha, Consumer<CommitData> consumer);

        /**
         * Streams the merge commits on the branch's own line: the first-parent chain from
         * {@code headSha}, stopping at the first commit reachable from {@code excludedSha} (null
         * for the whole history). Each comes with the commits it brought onto the branch.
         */
        void forEachMainlineMerge(String headSha, String excludedSha, Consumer<MainlineMerge> consumer);

        /** All local branches, remote-tracking branches and tags. */
        List<RefData> refs();

        @Override
        void close();
    }

    record CommitData(String sha, String message, String authorName, String authorEmail,
            String committerName, String committerEmail, Instant authoredAt, Instant committedAt,
            int parentCount, List<FileChangeData> files) {
    }

    /** @param broughtIn commits reachable from the merge but not from its first parent, the merge excluded */
    record MainlineMerge(String sha, List<String> broughtIn) {
    }

    record FileChangeData(String path, String previousPath, ChangeType changeType, int linesAdded,
            int linesDeleted, boolean binary) {
    }

    record RefData(RefType refType, String name, String targetSha, Instant taggedAt) {
    }
}
