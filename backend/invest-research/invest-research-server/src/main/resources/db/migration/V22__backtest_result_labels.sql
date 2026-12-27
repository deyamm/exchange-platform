-- Mutable B result annotations are separate from immutable plans, attempts and analyses.
CREATE TABLE research_backtest_result_annotation (
    attempt_id VARCHAR(40) NOT NULL PRIMARY KEY,
    task_id VARCHAR(40) NOT NULL,
    revision BIGINT NOT NULL,
    KEY idx_backtest_annotation_task (task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_backtest_result_tag (
    attempt_id VARCHAR(40) NOT NULL,
    label VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    PRIMARY KEY (attempt_id, label),
    KEY idx_backtest_result_label (label, attempt_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
