-- 第三批：通知中心与公告 / AI 今日简报 / 周报素材打通 / 图片提问

-- 待办：完成时间，用于按时间段把已完成的待办带入周报
ALTER TABLE portal_todo ADD COLUMN done_time TIMESTAMP;

-- 工作记录：来源记录的编号（由待办带入时为待办 id）
ALTER TABLE portal_work_log ADD COLUMN source_id BIGINT;

-- 供应商：是否支持图片输入（截图提问）
ALTER TABLE model_provider ADD COLUMN vision TINYINT DEFAULT 0;

-- 公告（管理员发布，status 为 1 时对所有人可见）
CREATE TABLE portal_notice (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    title       VARCHAR(100) NOT NULL,
    content     TEXT,
    level       VARCHAR(16)  DEFAULT 'info',
    link        VARCHAR(255),
    status      TINYINT      DEFAULT 1,
    create_by   BIGINT,
    deleted     TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_portal_notice_status ON portal_notice (status);

-- 公告已读记录
CREATE TABLE portal_notice_read (
    user_id    BIGINT   NOT NULL,
    notice_id  BIGINT   NOT NULL,
    read_time  TIMESTAMP,
    PRIMARY KEY (user_id, notice_id)
);
