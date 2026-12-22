-- 用户个人宫格排序（仅记录用户手动拖动过的应用；未记录的应用按管理员设置的默认顺序排在后面）

CREATE TABLE portal_user_app_sort (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT   NOT NULL,
    app_id      BIGINT   NOT NULL,
    sort_no     INT      NOT NULL,
    create_time TIMESTAMP,
    update_time TIMESTAMP,
    deleted     TINYINT   DEFAULT 0,
    CONSTRAINT uk_user_app_sort UNIQUE (user_id, app_id)
);
CREATE INDEX idx_user_app_sort_user ON portal_user_app_sort (user_id);
