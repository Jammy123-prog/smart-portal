-- 第一轮打磨：角色、收藏、访问记录、调用统计、系统提示词

ALTER TABLE sys_user ADD COLUMN role VARCHAR(32) DEFAULT 'user' NOT NULL;
UPDATE sys_user SET role = 'admin' WHERE username = 'admin';

ALTER TABLE model_provider ADD COLUMN system_prompt TEXT;

CREATE TABLE portal_favorite (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT   NOT NULL,
    app_id      BIGINT   NOT NULL,
    create_time TIMESTAMP,
    CONSTRAINT uk_portal_favorite UNIQUE (user_id, app_id)
);

CREATE TABLE portal_app_access (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT   NOT NULL,
    app_id      BIGINT   NOT NULL,
    create_time TIMESTAMP
);
CREATE INDEX idx_app_access_user ON portal_app_access (user_id, create_time);

CREATE TABLE model_usage_log (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id           BIGINT,
    provider_code     VARCHAR(32),
    model_name        VARCHAR(64),
    prompt_tokens     INT,
    completion_tokens INT,
    cost_ms           INT,
    success           TINYINT,
    error_msg         VARCHAR(500),
    create_time       TIMESTAMP
);
CREATE INDEX idx_usage_log_time ON model_usage_log (create_time);
