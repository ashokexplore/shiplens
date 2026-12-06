-- The change that brought a commit onto the scanned branch: the commit itself when it sits on
-- the branch's own (first-parent) line, otherwise the merge on that line that brought it in.
-- Null until the repository is next scanned; readers then treat the commit as its own change.
ALTER TABLE git_commit
    ADD COLUMN landed_by_id bigint REFERENCES git_commit (id) ON DELETE SET NULL;
CREATE INDEX ix_git_commit_landed_by ON git_commit (landed_by_id);
