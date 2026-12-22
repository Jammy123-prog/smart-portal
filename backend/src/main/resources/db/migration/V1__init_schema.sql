-- 通用初始化脚本：同时兼容 MySQL 8 与 H2(MySQL 模式)

CREATE TABLE sys_user (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    username    VARCHAR(64)  NOT NULL,
    password    VARCHAR(100) NOT NULL,
    nickname    VARCHAR(64),
    avatar      VARCHAR(255),
    status      TINYINT      DEFAULT 1,
    deleted     TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP,
    CONSTRAINT uk_sys_user_username UNIQUE (username)
);

CREATE TABLE portal_category (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(32)  NOT NULL,
    name        VARCHAR(32)  NOT NULL,
    description VARCHAR(200),
    sort        INT          DEFAULT 0,
    status      TINYINT      DEFAULT 1,
    deleted     TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP,
    CONSTRAINT uk_portal_category_code UNIQUE (code)
);

CREATE TABLE portal_app (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    category_id BIGINT       NOT NULL,
    name        VARCHAR(32)  NOT NULL,
    url         VARCHAR(500) NOT NULL,
    icon        VARCHAR(500),
    icon_bg     VARCHAR(7),
    description VARCHAR(200),
    open_mode   VARCHAR(16)  DEFAULT 'BLANK',
    sort        INT          DEFAULT 0,
    status      TINYINT      DEFAULT 1,
    deleted     TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_portal_app_category ON portal_app (category_id);

CREATE TABLE model_provider (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    code            VARCHAR(32)  NOT NULL,
    name            VARCHAR(32)  NOT NULL,
    type            VARCHAR(32)  NOT NULL,
    base_url        VARCHAR(255) NOT NULL,
    api_key         VARCHAR(512),
    model_name      VARCHAR(64)  NOT NULL,
    temperature     DOUBLE       DEFAULT 0.7,
    max_tokens      INT          DEFAULT 2048,
    timeout_seconds INT          DEFAULT 120,
    enabled         TINYINT      DEFAULT 1,
    is_default      TINYINT      DEFAULT 0,
    sort            INT          DEFAULT 0,
    remark          VARCHAR(200),
    deleted         TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP,
    CONSTRAINT uk_model_provider_code UNIQUE (code)
);

CREATE TABLE chat_conversation (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id       BIGINT      NOT NULL,
    title         VARCHAR(64),
    provider_code VARCHAR(32),
    deleted       TINYINT     DEFAULT 0,
    create_time   TIMESTAMP,
    update_time   TIMESTAMP
);
CREATE INDEX idx_chat_conversation_user ON chat_conversation (user_id);

CREATE TABLE chat_message (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT       NOT NULL,
    role            VARCHAR(16)  NOT NULL,
    content         TEXT,
    tokens          INT,
    create_time     TIMESTAMP
);
CREATE INDEX idx_chat_message_conversation ON chat_message (conversation_id);
