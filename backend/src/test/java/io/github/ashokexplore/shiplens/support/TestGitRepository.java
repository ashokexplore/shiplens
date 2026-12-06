package io.github.ashokexplore.shiplens.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.StoredConfig;

/** Builds a real Git repository on disk for tests. Each commit is one minute after the last. */
public final class TestGitRepository implements AutoCloseable {

    private final Git git;
    private final Path directory;
    private Instant clock = Instant.parse("2026-09-01T09:00:00Z");

    private TestGitRepository(Git git, Path directory) {
        this.git = git;
        this.directory = directory;
    }

    public static TestGitRepository init(Path directory) {
        try {
            Git git = Git.init().setDirectory(directory.toFile()).setInitialBranch("main").call();
            // Pin everything a developer's global Git config could otherwise change.
            StoredConfig config = git.getRepository().getConfig();
            config.setString("user", null, "name", "Merge Bot");
            config.setString("user", null, "email", "merge.bot@example.com");
            config.setBoolean("commit", null, "gpgsign", false);
            config.setBoolean("tag", null, "gpgsign", false);
            config.setString("core", null, "autocrlf", "false");
            config.save();
            return new TestGitRepository(git, directory);
        } catch (GitAPIException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public Path directory() {
        return directory;
    }

    public TestGitRepository write(String path, String content) {
        return write(path, content.getBytes(StandardCharsets.UTF_8));
    }

    public TestGitRepository write(String path, byte[] content) {
        try {
            Path file = directory.resolve(path);
            Files.createDirectories(file.getParent());
            Files.write(file, content);
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public TestGitRepository delete(String path) {
        try {
            Files.delete(directory.resolve(path));
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public TestGitRepository move(String from, String to) {
        try {
            Path target = directory.resolve(to);
            Files.createDirectories(target.getParent());
            Files.move(directory.resolve(from), target);
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Stages every change in the working tree and commits it. @return the commit SHA */
    public String commit(String message, String authorName, String authorEmail) {
        return commit(message, authorName, authorEmail, false);
    }

    public String amend(String message, String authorName, String authorEmail) {
        return commit(message, authorName, authorEmail, true);
    }

    private String commit(String message, String authorName, String authorEmail, boolean amend) {
        try {
            git.add().addFilepattern(".").call();
            git.add().setUpdate(true).addFilepattern(".").call();
            PersonIdent ident = new PersonIdent(authorName, authorEmail, tick(), ZoneOffset.UTC);
            return git.commit().setMessage(message).setAuthor(ident).setCommitter(ident)
                    .setSign(false).setAmend(amend).setAllowEmpty(true).call().name();
        } catch (GitAPIException e) {
            throw new IllegalStateException(e);
        }
    }

    public TestGitRepository createBranch(String name) {
        try {
            git.checkout().setCreateBranch(true).setName(name).call();
            return this;
        } catch (GitAPIException e) {
            throw new IllegalStateException(e);
        }
    }

    public TestGitRepository checkout(String name) {
        try {
            git.checkout().setName(name).call();
            return this;
        } catch (GitAPIException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Merges a branch into the current one with a real merge commit. @return the merge SHA */
    public String merge(String branch, String message) {
        try {
            return git.merge().include(git.getRepository().findRef(branch))
                    .setFastForward(MergeCommand.FastForwardMode.NO_FF)
                    .setCommit(true).setMessage(message).call().getNewHead().name();
        } catch (GitAPIException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Merges a branch into the current one as a pull request would: a real merge commit with the
     * given message and author, dated by this repository's clock. @return the merge SHA
     */
    public String merge(String branch, String message, String authorName, String authorEmail) {
        try {
            git.merge().include(git.getRepository().findRef(branch))
                    .setFastForward(MergeCommand.FastForwardMode.NO_FF).setCommit(false).call();
            return commit(message, authorName, authorEmail);
        } catch (GitAPIException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public TestGitRepository lightweightTag(String name) {
        try {
            git.tag().setName(name).setAnnotated(false).call();
            return this;
        } catch (GitAPIException e) {
            throw new IllegalStateException(e);
        }
    }

    public TestGitRepository annotatedTag(String name, String message) {
        try {
            git.tag().setName(name).setAnnotated(true).setMessage(message).setSigned(false)
                    .setTagger(new PersonIdent("Release Manager", "release@example.com", tick(), ZoneOffset.UTC))
                    .call();
            return this;
        } catch (GitAPIException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Packs loose objects, as a freshly cloned repository would be. */
    public TestGitRepository pack() {
        try {
            git.gc().call();
            return this;
        } catch (GitAPIException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Dates the next commit or tag at (one minute after) the given instant. */
    public TestGitRepository at(Instant instant) {
        clock = instant;
        return this;
    }

    private Instant tick() {
        clock = clock.plusSeconds(60);
        return clock;
    }

    @Override
    public void close() {
        git.close();
    }
}
