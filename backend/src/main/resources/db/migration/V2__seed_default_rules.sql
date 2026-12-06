-- Default engineering-effort categorization rules (FR4). Lower priority number wins when
-- several rules match. All are editable from Administration > Rules Configuration.
INSERT INTO rule_configuration
    (id, name, category, keywords, match_target, priority, enabled, system_default,
     created_at, updated_at, created_by, updated_by, version)
SELECT nextval('shiplens_seq'), r.name, r.category, r.keywords, 'COMMIT_MESSAGE', r.priority, true, true,
       now(), now(), 'system', 'system', 0
FROM (VALUES
    ('Security',       'SECURITY',       ARRAY['security', 'vulnerability', 'dependency', 'cve'],               10),
    ('Bug Fix',        'BUG_FIX',        ARRAY['fix', 'bug', 'issue', 'defect', 'hotfix'],                       20),
    ('Performance',    'PERFORMANCE',    ARRAY['performance', 'optimize', 'latency', 'cache', 'speed'],          30),
    ('Testing',        'TESTING',        ARRAY['test', 'tests', 'junit', 'coverage', 'mock'],                    40),
    ('Documentation',  'DOCUMENTATION',  ARRAY['docs', 'documentation', 'readme', 'javadoc', 'changelog'],       50),
    ('Infrastructure', 'INFRASTRUCTURE', ARRAY['build', 'pipeline', 'ci', 'deploy', 'docker', 'gradle', 'config'], 60),
    ('Technical Debt', 'TECHNICAL_DEBT', ARRAY['refactor', 'cleanup', 'restructure', 'simplify', 'deprecate'],   70),
    ('Refactoring',    'REFACTORING',    ARRAY['rename', 'extract', 'reorganize', 'modularize', 'move'],         80),
    ('Feature',        'FEATURE',        ARRAY['feature', 'enhancement', 'new', 'implement', 'add'],             90)
) AS r (name, category, keywords, priority);
