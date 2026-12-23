-- 出差助手：记录每次出差的起止日期、地点与事项，按任意时间段统计出差情况

CREATE TABLE portal_trip (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT        NOT NULL,
    start_date  DATE          NOT NULL,
    end_date    DATE          NOT NULL,
    destination VARCHAR(100)  NOT NULL,
    purpose     VARCHAR(500)  NOT NULL,
    type        VARCHAR(32)   DEFAULT 'other',
    remark      VARCHAR(2000),
    deleted     TINYINT       DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_trip_user_date ON portal_trip (user_id, start_date);

-- 在「应用管理」中内置「出差助手」，作为站内页面
INSERT INTO portal_app (category_id, name, url, icon_bg, description, open_mode, sort)
SELECT 2, '出差助手', '/travel', '#0E7490', '记录出差起止、地点与事项，按时间段统计出差情况', 'INTERNAL', 0
WHERE NOT EXISTS (SELECT 1 FROM portal_app WHERE name = '出差助手' AND deleted = 0);
