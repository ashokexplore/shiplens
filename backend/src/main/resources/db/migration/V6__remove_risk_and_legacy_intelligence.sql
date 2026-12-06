-- Risk scoring and the screens built on it (insights, trends, summaries, explanations and the
-- timeline) were removed: the dashboard is a delivery showcase read straight from the scanned
-- history. Everything in these tables was derived from that history, which is kept.
DROP TABLE IF EXISTS risk_factor;
DROP TABLE IF EXISTS risk_assessment;
DROP TABLE IF EXISTS risk_rule;
DROP TABLE IF EXISTS insight;
DROP TABLE IF EXISTS trend_snapshot;
DROP TABLE IF EXISTS executive_summary;
DROP TABLE IF EXISTS timeline_event;
