-- 周报助手：按日期记录工作内容，选定时间段后由模型生成周报，可套用 Word 模板

-- 工作记录（同一天可以有多条）
CREATE TABLE portal_work_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    work_date   DATE         NOT NULL,
    content     TEXT         NOT NULL,
    deleted     TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_work_log_user_date ON portal_work_log (user_id, work_date);

-- 每个用户一份 Word 周报模板（保存原文件，生成时沿用其版式）
CREATE TABLE portal_report_template (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    file_name   VARCHAR(255) NOT NULL,
    size        INT          DEFAULT 0,
    outline     TEXT,
    content     BLOB,
    deleted     TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_report_template_user ON portal_report_template (user_id);

-- 已生成的周报（content 为 Markdown，可编辑后再导出）
CREATE TABLE portal_report (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT        NOT NULL,
    title           VARCHAR(255)  NOT NULL,
    start_date      DATE          NOT NULL,
    end_date        DATE          NOT NULL,
    provider_code   VARCHAR(64),
    provider_name   VARCHAR(64),
    template_name   VARCHAR(255),
    requirements    TEXT,
    log_count       INT           DEFAULT 0,
    content         TEXT,
    deleted         TINYINT       DEFAULT 0,
    create_time     TIMESTAMP,
    update_time     TIMESTAMP
);
CREATE INDEX idx_report_user ON portal_report (user_id, start_date);

-- 在「应用管理」中内置「周报助手」，作为站内页面（open_mode = INTERNAL，url 为站内路径）
INSERT INTO portal_app (category_id, name, url, icon_bg, description, open_mode, sort)
SELECT 2, '周报助手', '/report', '#C2410C', '每天记录工作内容，一键生成周报', 'INTERNAL', 0
WHERE NOT EXISTS (SELECT 1 FROM portal_app WHERE name = '周报助手' AND deleted = 0);
