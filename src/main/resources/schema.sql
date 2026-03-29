-- H2 数据库初始化脚本
-- 创建 MR 审查日志表
CREATE TABLE IF NOT EXISTS mr_review_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_name VARCHAR(255) NOT NULL,
    author VARCHAR(255) NOT NULL,
    source_branch VARCHAR(255) NOT NULL,
    target_branch VARCHAR(255) NOT NULL,
    updated_at BIGINT NOT NULL,
    commit_messages CLOB,
    score INT,
    url VARCHAR(1000),
    review_result CLOB,
    additions INT DEFAULT 0,
    deletions INT DEFAULT 0,
    last_commit_id VARCHAR(255) DEFAULT ''
);

-- 创建索引
CREATE INDEX IF NOT EXISTS idx_mr_updated_at ON mr_review_log(updated_at);
CREATE INDEX IF NOT EXISTS idx_mr_project_name ON mr_review_log(project_name);
CREATE INDEX IF NOT EXISTS idx_mr_author ON mr_review_log(author);

-- 创建 Push 审查日志表
CREATE TABLE IF NOT EXISTS push_review_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_name VARCHAR(255) NOT NULL,
    author VARCHAR(255) NOT NULL,
    branch VARCHAR(255) NOT NULL,
    updated_at BIGINT NOT NULL,
    commit_messages CLOB,
    score INT,
    review_result CLOB,
    additions INT DEFAULT 0,
    deletions INT DEFAULT 0
);

-- 创建索引
CREATE INDEX IF NOT EXISTS idx_push_updated_at ON push_review_log(updated_at);
CREATE INDEX IF NOT EXISTS idx_push_project_name ON push_review_log(project_name);
CREATE INDEX IF NOT EXISTS idx_push_author ON push_review_log(author);
CREATE INDEX IF NOT EXISTS idx_push_branch ON push_review_log(branch);

-- 创建轮询状态表
CREATE TABLE IF NOT EXISTS polling_state (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id VARCHAR(255) NOT NULL,
    branch VARCHAR(255) NOT NULL,
    last_commit_id VARCHAR(255),
    last_polled_at BIGINT,
    CONSTRAINT uk_project_branch UNIQUE (project_id, branch)
);

-- 创建索引
CREATE INDEX IF NOT EXISTS idx_polling_project ON polling_state(project_id);
