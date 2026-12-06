-- Phase 4: configurable risk scoring (FR6).
-- One row per risk factor. A factor scores 0 points up to threshold_value, max_points from
-- ceiling_value, and a proportional share in between. parameter_value is the size that makes a
-- commit "large" for the three factors that need one.
CREATE TABLE risk_rule (
    id              bigint         PRIMARY KEY,
    factor_type     varchar(50)    NOT NULL,
    enabled         boolean        NOT NULL DEFAULT true,
    max_points      integer        NOT NULL,
    threshold_value numeric(14, 2) NOT NULL,
    ceiling_value   numeric(14, 2) NOT NULL,
    parameter_value integer,
    created_at      timestamptz    NOT NULL,
    updated_at      timestamptz    NOT NULL,
    created_by      varchar(100)   NOT NULL,
    updated_by      varchar(100)   NOT NULL,
    version         bigint         NOT NULL DEFAULT 0,
    CONSTRAINT uq_risk_rule_factor UNIQUE (factor_type),
    CONSTRAINT ck_risk_rule_points CHECK (max_points BETWEEN 0 AND 100),
    CONSTRAINT ck_risk_rule_range  CHECK (threshold_value >= 0 AND ceiling_value > threshold_value)
);

INSERT INTO risk_rule
    (id, factor_type, enabled, max_points, threshold_value, ceiling_value, parameter_value,
     created_at, updated_at, created_by, updated_by, version)
SELECT nextval('shiplens_seq'), r.factor_type, true, r.max_points, r.threshold_value, r.ceiling_value,
       r.parameter_value, now(), now(), 'system', 'system', 0
FROM (VALUES
    ('FILES_CHANGED',               10,  25, 150, NULL),  -- distinct files changed per week
    ('LARGE_COMMITS',               10,   5,  30, 500),   -- % of commits changing >= 500 lines
    ('LARGE_CHANGE_SETS',           10,   5,  25, 20),    -- % of commits touching >= 20 files
    ('FREQUENT_REWORK',             15,  15,  50, NULL),  -- % of file changes that are rework
    ('SINGLE_DEVELOPER_DEPENDENCY', 15,  50,  90, NULL),  -- % of commits by the top contributor
    ('MODULE_VOLATILITY',           10,  30,  70, NULL),  -- % of changed lines in the busiest folder
    ('RAPID_CHANGE_FREQUENCY',      10,  20, 100, NULL),  -- commits per week
    ('OWNERSHIP_CONCENTRATION',     10,  40,  90, NULL),  -- % of repeatedly changed files with one author
    ('LARGE_DELETIONS',             10,   2,  15, 300)    -- % of commits deleting >= 300 lines
) AS r (factor_type, max_points, threshold_value, ceiling_value, parameter_value);

-- Stored assessments record how much activity they were based on, and each factor keeps the
-- range it was scored against, so an old snapshot stays explainable after rules change.
ALTER TABLE risk_assessment ADD COLUMN commits_analysed integer NOT NULL DEFAULT 0;
ALTER TABLE risk_assessment ADD COLUMN sufficient_data  boolean NOT NULL DEFAULT true;
ALTER TABLE risk_factor     ADD COLUMN ceiling_value    numeric(14, 2);
ALTER TABLE risk_factor     ADD COLUMN max_points       integer NOT NULL DEFAULT 0;

CREATE INDEX ix_risk_assessment_repo_window ON risk_assessment (repository_id, window_type, window_end);
