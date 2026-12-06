-- Phase 2: at most one queued or running scan per repository, enforced by the database so
-- two simultaneous requests cannot both start.
CREATE UNIQUE INDEX uq_repository_scan_active
    ON repository_scan (repository_id)
    WHERE status IN ('QUEUED', 'RUNNING');

-- Incremental scans look up which SHAs of a batch are already stored.
-- (uq_git_commit_repo_sha already covers that lookup; no extra index needed.)
