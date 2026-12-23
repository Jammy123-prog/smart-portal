-- 项目管理助手：记录手头的项目及其进度、到期时间，下挂进展记录、节点、卡点、所需资源与审批

CREATE TABLE pm_project (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT        NOT NULL,
    name        VARCHAR(100)  NOT NULL,
    description VARCHAR(2000),
    -- active 进行中 / paused 已暂停 / done 已完成 / closed 已终止
    status      VARCHAR(16)   DEFAULT 'active',
    -- high 高 / normal 普通 / low 低
    priority    VARCHAR(16)   DEFAULT 'normal',
    progress    INT           DEFAULT 0,
    start_date  DATE,
    due_date    DATE,
    -- 默认审批领导（各审批事项可以单独指定）
    leader      VARCHAR(100),
    deleted     TINYINT       DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_pm_project_user ON pm_project (user_id, status);

-- 进展记录：某天的工作进展，可以同时更新项目进度
CREATE TABLE pm_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id  BIGINT        NOT NULL,
    work_date   DATE          NOT NULL,
    content     VARCHAR(2000) NOT NULL,
    progress    INT,
    deleted     TINYINT       DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_pm_log_project ON pm_log (project_id, work_date);

-- 节点（里程碑）
CREATE TABLE pm_milestone (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id  BIGINT        NOT NULL,
    title       VARCHAR(200)  NOT NULL,
    due_date    DATE,
    -- pending 未完成 / done 已完成
    status      VARCHAR(16)   DEFAULT 'pending',
    done_date   DATE,
    deleted     TINYINT       DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_pm_milestone_project ON pm_milestone (project_id);

-- 卡点：阻碍项目推进的问题
CREATE TABLE pm_blocker (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id   BIGINT        NOT NULL,
    title        VARCHAR(200)  NOT NULL,
    detail       VARCHAR(2000),
    -- 负责协调解决的人
    owner        VARCHAR(100),
    raised_date  DATE,
    -- open 未解决 / resolved 已解决
    status       VARCHAR(16)   DEFAULT 'open',
    resolved_date DATE,
    resolution   VARCHAR(2000),
    deleted      TINYINT       DEFAULT 0,
    create_time  TIMESTAMP,
    update_time  TIMESTAMP
);
CREATE INDEX idx_pm_blocker_project ON pm_blocker (project_id);

-- 所需资源：人力、设备、环境、预算等
CREATE TABLE pm_resource (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id  BIGINT        NOT NULL,
    name        VARCHAR(100)  NOT NULL,
    amount      VARCHAR(100),
    -- pending 未到位 / ready 已到位
    status      VARCHAR(16)   DEFAULT 'pending',
    note        VARCHAR(500),
    deleted     TINYINT       DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_pm_resource_project ON pm_resource (project_id);

-- 审批事项
CREATE TABLE pm_approval (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id  BIGINT        NOT NULL,
    title       VARCHAR(200)  NOT NULL,
    -- 审批领导
    approver    VARCHAR(100),
    submit_date DATE,
    -- pending 审批中 / approved 已通过 / rejected 已驳回
    status      VARCHAR(16)   DEFAULT 'pending',
    result_date DATE,
    remark      VARCHAR(1000),
    deleted     TINYINT       DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_pm_approval_project ON pm_approval (project_id);

-- 在「应用管理」中内置「项目管理助手」，作为站内页面
INSERT INTO portal_app (category_id, name, url, icon_bg, description, open_mode, sort)
SELECT 2, '项目管理助手', '/projects', '#6D28D9', '记录项目进度、到期时间、节点、卡点、资源与审批', 'INTERNAL', 0
WHERE NOT EXISTS (SELECT 1 FROM portal_app WHERE name = '项目管理助手' AND deleted = 0);
