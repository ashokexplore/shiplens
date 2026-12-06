-- ShipLens Phase 1 baseline schema (PostgreSQL)
-- Bounded contexts: portfolio, scanning, analytics, risk, intelligence, shared (audit)

-- One pooled sequence for all surrogate keys; INCREMENT 50 matches the Hibernate allocation
-- size so bulk commit / commit_file inserts can be JDBC-batched.
CREATE SEQUENCE shiplens_seq START WITH 1000 INCREMENT BY 50;

-- ============================================================ portfolio
CREATE TABLE application (
    id            bigint       PRIMARY KEY,
    app_code      varchar(50)  NOT NULL,
    name          varchar(200) NOT NULL,
    business_area varchar(200),
    description   text,
    active        boolean      NOT NULL DEFAULT true,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    created_by    varchar(100) NOT NULL,
    updated_by    varchar(100) NOT NULL,
    version       bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uq_application_app_code UNIQUE (app_code)
);

CREATE TABLE repository (
    id                       bigint        PRIMARY KEY,
    application_id           bigint        NOT NULL REFERENCES application (id),
    name                     varchar(200)  NOT NULL,
    local_path               varchar(1000) NOT NULL,
    remote_url               varchar(1000),
    branch_name              varchar(255)  NOT NULL DEFAULT 'main',
    active                   boolean       NOT NULL DEFAULT true,
    last_scanned_commit_sha  varchar(40),
    last_scanned_at          timestamptz,
    created_at               timestamptz   NOT NULL,
    updated_at               timestamptz   NOT NULL,
    created_by               varchar(100)  NOT NULL,
    updated_by               varchar(100)  NOT NULL,
    version                  bigint        NOT NULL DEFAULT 0,
    CONSTRAINT uq_repository_app_path_branch UNIQUE (application_id, local_path, branch_name)
);

-- ============================================================ scanning
CREATE TABLE repository_scan (
    id               bigint       PRIMARY KEY,
    repository_id    bigint       NOT NULL REFERENCES repository (id),
    scan_type        varchar(20)  NOT NULL,
    status           varchar(20)  NOT NULL,
    triggered_by     varchar(100) NOT NULL,
    requested_at     timestamptz  NOT NULL,
    started_at       timestamptz,
    completed_at     timestamptz,
    base_commit_sha  varchar(40),
    head_commit_sha  varchar(40),
    commits_scanned  integer      NOT NULL DEFAULT 0,
    files_scanned    integer      NOT NULL DEFAULT 0,
    branches_found   integer      NOT NULL DEFAULT 0,
    tags_found       integer      NOT NULL DEFAULT 0,
    error_message    text,
    CONSTRAINT ck_scan_type   CHECK (scan_type IN ('FULL', 'INCREMENTAL')),
    CONSTRAINT ck_scan_status CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED'))
);
CREATE INDEX ix_scan_repository_requested ON repository_scan (repository_id, requested_at DESC);

CREATE TABLE contributor (
    id           bigint       PRIMARY KEY,
    email        varchar(320) NOT NULL,
    display_name varchar(200) NOT NULL,
    CONSTRAINT uq_contributor_email UNIQUE (email)
);

CREATE TABLE git_ref (
    id                bigint       PRIMARY KEY,
    repository_id     bigint       NOT NULL REFERENCES repository (id),
    ref_type          varchar(20)  NOT NULL,
    name              varchar(500) NOT NULL,
    target_sha        varchar(40)  NOT NULL,
    release_tag       boolean      NOT NULL DEFAULT false,
    tagged_at         timestamptz,
    last_seen_scan_id bigint       REFERENCES repository_scan (id),
    CONSTRAINT uq_git_ref UNIQUE (repository_id, ref_type, name),
    CONSTRAINT ck_git_ref_type CHECK (ref_type IN ('BRANCH', 'TAG'))
);

-- "commit" is an SQL keyword, hence git_commit.
CREATE TABLE git_commit (
    id            bigint       PRIMARY KEY,
    repository_id bigint       NOT NULL REFERENCES repository (id),
    scan_id       bigint       NOT NULL REFERENCES repository_scan (id),
    sha           varchar(40)  NOT NULL,
    subject       varchar(500) NOT NULL,
    message       text,
    author_id     bigint       NOT NULL REFERENCES contributor (id),
    committer_id  bigint       NOT NULL REFERENCES contributor (id),
    authored_at   timestamptz  NOT NULL,
    committed_at  timestamptz  NOT NULL,
    parent_count  integer      NOT NULL,
    merge_commit  boolean      NOT NULL DEFAULT false,
    files_changed integer      NOT NULL DEFAULT 0,
    lines_added   integer      NOT NULL DEFAULT 0,
    lines_deleted integer      NOT NULL DEFAULT 0,
    CONSTRAINT uq_git_commit_repo_sha UNIQUE (repository_id, sha)
);
CREATE INDEX ix_git_commit_repo_committed   ON git_commit (repository_id, committed_at DESC);
CREATE INDEX ix_git_commit_author_committed ON git_commit (author_id, committed_at DESC);

-- Highest-volume table. repository_id / committed_at / directory_path are denormalised from
-- the parent commit so window-bounded hotspot roll-ups never join back to git_commit.
CREATE TABLE commit_file (
    id             bigint      PRIMARY KEY,
    commit_id      bigint      NOT NULL REFERENCES git_commit (id) ON DELETE CASCADE,
    repository_id  bigint      NOT NULL REFERENCES repository (id),
    file_path      text        NOT NULL,
    directory_path text        NOT NULL,
    previous_path  text,
    change_type    varchar(20) NOT NULL,
    lines_added    integer     NOT NULL DEFAULT 0,
    lines_deleted  integer     NOT NULL DEFAULT 0,
    binary_file    boolean     NOT NULL DEFAULT false,
    committed_at   timestamptz NOT NULL,
    CONSTRAINT ck_commit_file_change_type
        CHECK (change_type IN ('ADDED', 'MODIFIED', 'DELETED', 'RENAMED', 'COPIED'))
);
CREATE INDEX ix_commit_file_commit         ON commit_file (commit_id);
CREATE INDEX ix_commit_file_repo_committed ON commit_file (repository_id, committed_at);
CREATE INDEX ix_commit_file_repo_path      ON commit_file (repository_id, file_path);
CREATE INDEX ix_commit_file_repo_directory ON commit_file (repository_id, directory_path);

-- ============================================================ analytics
CREATE TABLE rule_configuration (
    id             bigint       PRIMARY KEY,
    name           varchar(200) NOT NULL,
    category       varchar(30)  NOT NULL,
    keywords       text[]       NOT NULL,
    match_target   varchar(30)  NOT NULL DEFAULT 'COMMIT_MESSAGE',
    priority       integer      NOT NULL,
    enabled        boolean      NOT NULL DEFAULT true,
    system_default boolean      NOT NULL DEFAULT false,
    created_at     timestamptz  NOT NULL,
    updated_at     timestamptz  NOT NULL,
    created_by     varchar(100) NOT NULL,
    updated_by     varchar(100) NOT NULL,
    version        bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uq_rule_configuration_name UNIQUE (name)
);

-- One classification row per commit; kept apart from git_commit so rule changes can
-- re-classify without touching scanned facts.
CREATE TABLE engineering_effort (
    id              bigint       PRIMARY KEY,
    commit_id       bigint       NOT NULL REFERENCES git_commit (id) ON DELETE CASCADE,
    repository_id   bigint       NOT NULL REFERENCES repository (id),
    category        varchar(30)  NOT NULL,
    rule_id         bigint       REFERENCES rule_configuration (id) ON DELETE SET NULL,
    matched_keyword varchar(200),
    classified_at   timestamptz  NOT NULL,
    CONSTRAINT uq_engineering_effort_commit UNIQUE (commit_id)
);
CREATE INDEX ix_engineering_effort_repo_category ON engineering_effort (repository_id, category);

CREATE TABLE component (
    id             bigint        PRIMARY KEY,
    repository_id  bigint        NOT NULL REFERENCES repository (id),
    parent_id      bigint        REFERENCES component (id),
    name           varchar(200)  NOT NULL,
    path           varchar(1000) NOT NULL,
    component_type varchar(20)   NOT NULL,
    source         varchar(20)   NOT NULL,
    active         boolean       NOT NULL DEFAULT true,
    created_at     timestamptz   NOT NULL,
    updated_at     timestamptz   NOT NULL,
    created_by     varchar(100)  NOT NULL,
    updated_by     varchar(100)  NOT NULL,
    version        bigint        NOT NULL DEFAULT 0,
    CONSTRAINT uq_component_repo_path UNIQUE (repository_id, path)
);

CREATE TABLE hotspot (
    id                    bigint        PRIMARY KEY,
    repository_id         bigint        NOT NULL REFERENCES repository (id),
    scan_id               bigint        REFERENCES repository_scan (id),
    window_type           varchar(20)   NOT NULL,
    window_start          date          NOT NULL,
    window_end            date          NOT NULL,
    target_type           varchar(20)   NOT NULL,
    hotspot_type          varchar(20)   NOT NULL,
    component_id          bigint        REFERENCES component (id),
    target_path           text          NOT NULL,
    modification_count    integer       NOT NULL,
    distinct_contributors integer       NOT NULL DEFAULT 0,
    lines_added           integer       NOT NULL DEFAULT 0,
    lines_deleted         integer       NOT NULL DEFAULT 0,
    rework_count          integer       NOT NULL DEFAULT 0,
    score                 numeric(7, 2) NOT NULL DEFAULT 0,
    rank_position         integer       NOT NULL,
    generated_at          timestamptz   NOT NULL
);
CREATE INDEX ix_hotspot_repo_window ON hotspot (repository_id, window_type, window_end, rank_position);

-- ============================================================ risk
CREATE TABLE risk_assessment (
    id             bigint      PRIMARY KEY,
    application_id bigint      NOT NULL REFERENCES application (id),
    repository_id  bigint      REFERENCES repository (id),
    component_id   bigint      REFERENCES component (id),
    scope          varchar(20) NOT NULL,
    target_path    text,
    window_type    varchar(20) NOT NULL,
    window_start   date        NOT NULL,
    window_end     date        NOT NULL,
    score          integer     NOT NULL,
    risk_level     varchar(20) NOT NULL,
    summary        text,
    generated_at   timestamptz NOT NULL,
    CONSTRAINT ck_risk_assessment_score CHECK (score BETWEEN 0 AND 100),
    CONSTRAINT ck_risk_assessment_level CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL'))
);
CREATE INDEX ix_risk_assessment_app_window ON risk_assessment (application_id, window_type, window_end);

-- Each factor row is one line of the "why" behind a score.
CREATE TABLE risk_factor (
    id                 bigint         PRIMARY KEY,
    risk_assessment_id bigint         NOT NULL REFERENCES risk_assessment (id) ON DELETE CASCADE,
    factor_type        varchar(50)    NOT NULL,
    observed_value     numeric(14, 2),
    threshold_value    numeric(14, 2),
    points             integer        NOT NULL,
    explanation        text           NOT NULL
);
CREATE INDEX ix_risk_factor_assessment ON risk_factor (risk_assessment_id);

-- ============================================================ intelligence
CREATE TABLE insight (
    id             bigint       PRIMARY KEY,
    application_id bigint       NOT NULL REFERENCES application (id),
    repository_id  bigint       REFERENCES repository (id),
    window_type    varchar(20)  NOT NULL,
    window_start   date         NOT NULL,
    window_end     date         NOT NULL,
    insight_type   varchar(50)  NOT NULL,
    severity       varchar(20)  NOT NULL,
    title          varchar(300) NOT NULL,
    narrative      text         NOT NULL,
    evidence       jsonb,
    generated_at   timestamptz  NOT NULL
);
CREATE INDEX ix_insight_app_window ON insight (application_id, window_type, window_end);

CREATE TABLE trend_snapshot (
    id                        bigint        PRIMARY KEY,
    application_id            bigint        NOT NULL REFERENCES application (id),
    repository_id             bigint        REFERENCES repository (id),
    scan_id                   bigint        REFERENCES repository_scan (id),
    window_type               varchar(20)   NOT NULL,
    window_start              date          NOT NULL,
    window_end                date          NOT NULL,
    commit_count              integer       NOT NULL DEFAULT 0,
    merge_commit_count        integer       NOT NULL DEFAULT 0,
    active_contributors       integer       NOT NULL DEFAULT 0,
    files_changed             integer       NOT NULL DEFAULT 0,
    lines_added               bigint        NOT NULL DEFAULT 0,
    lines_deleted             bigint        NOT NULL DEFAULT 0,
    release_count             integer       NOT NULL DEFAULT 0,
    effort_breakdown          jsonb         NOT NULL DEFAULT '{}'::jsonb,
    risk_score                integer,
    risk_level                varchar(20),
    top_contributor_share_pct numeric(5, 2),
    generated_at              timestamptz   NOT NULL
);
CREATE INDEX ix_trend_snapshot_app_window ON trend_snapshot (application_id, window_type, window_end);

CREATE TABLE executive_summary (
    id             bigint       PRIMARY KEY,
    application_id bigint       NOT NULL REFERENCES application (id),
    window_type    varchar(20)  NOT NULL,
    window_start   date         NOT NULL,
    window_end     date         NOT NULL,
    summary_type   varchar(40)  NOT NULL,
    headline       varchar(500) NOT NULL,
    narrative      text         NOT NULL,
    sections       jsonb,
    generated_at   timestamptz  NOT NULL
);
CREATE INDEX ix_executive_summary_app ON executive_summary (application_id, summary_type, generated_at DESC);

CREATE TABLE timeline_event (
    id             bigint       PRIMARY KEY,
    application_id bigint       NOT NULL REFERENCES application (id),
    repository_id  bigint       REFERENCES repository (id),
    event_type     varchar(40)  NOT NULL,
    occurred_at    timestamptz  NOT NULL,
    title          varchar(300) NOT NULL,
    description    text,
    category       varchar(30),
    risk_level     varchar(20),
    contributor_id bigint       REFERENCES contributor (id),
    commit_id      bigint       REFERENCES git_commit (id) ON DELETE SET NULL,
    git_ref_id     bigint       REFERENCES git_ref (id) ON DELETE SET NULL,
    metadata       jsonb
);
CREATE INDEX ix_timeline_event_app_occurred ON timeline_event (application_id, occurred_at DESC);

-- ============================================================ shared: audit trail
CREATE TABLE audit_event (
    id          bigint       PRIMARY KEY,
    occurred_at timestamptz  NOT NULL,
    actor       varchar(100) NOT NULL,
    action      varchar(100) NOT NULL,
    entity_type varchar(100) NOT NULL,
    entity_id   varchar(100),
    detail      jsonb
);
CREATE INDEX ix_audit_event_entity   ON audit_event (entity_type, entity_id);
CREATE INDEX ix_audit_event_occurred ON audit_event (occurred_at DESC);
