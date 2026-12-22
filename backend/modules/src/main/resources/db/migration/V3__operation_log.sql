CREATE TABLE sys_operation_log (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    operator_id BIGINT NOT NULL,
    operation_name VARCHAR(128) NOT NULL,
    trace_id VARCHAR(64) NOT NULL,
    succeeded BOOLEAN NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    duration_ms BIGINT NOT NULL,
    INDEX idx_operation_log_trace_id (trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
