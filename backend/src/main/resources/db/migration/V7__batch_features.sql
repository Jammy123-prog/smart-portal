-- 第五轮：模型对比 / 智能体 / 故障降级 / 费用与配额 / 小组件

-- 供应商：备用模型、单价与每日费用上限
ALTER TABLE model_provider ADD COLUMN fallback_id   BIGINT;
ALTER TABLE model_provider ADD COLUMN input_price   DECIMAL(12,4) DEFAULT 0;
ALTER TABLE model_provider ADD COLUMN output_price  DECIMAL(12,4) DEFAULT 0;
ALTER TABLE model_provider ADD COLUMN daily_limit   DECIMAL(12,4);
ALTER TABLE model_provider ADD COLUMN limit_action  VARCHAR(16) DEFAULT 'WARN';

-- 调用日志：费用、调用场景、是否为估算值
ALTER TABLE model_usage_log ADD COLUMN cost      DECIMAL(14,6);
ALTER TABLE model_usage_log ADD COLUMN scene     VARCHAR(16);
ALTER TABLE model_usage_log ADD COLUMN estimated TINYINT DEFAULT 0;

-- 会话记录所属智能体
ALTER TABLE chat_conversation ADD COLUMN agent_id BIGINT;

CREATE TABLE model_agent (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    name          VARCHAR(20)  NOT NULL,
    icon          VARCHAR(500),
    icon_bg       VARCHAR(7),
    description   VARCHAR(200),
    system_prompt TEXT         NOT NULL,
    provider_code VARCHAR(32),
    temperature   DOUBLE,
    sort          INT          DEFAULT 0,
    status        TINYINT      DEFAULT 1,
    deleted       TINYINT      DEFAULT 0,
    create_time   TIMESTAMP,
    update_time   TIMESTAMP
);

INSERT INTO model_agent (name, icon_bg, description, system_prompt, sort) VALUES
('通用助手', '#2f7cf6', '回答准确、简洁的日常助手',
 '你是一个乐于助人的 AI 助手，回答准确、简洁，使用简体中文。', 1),
('代码专家', '#1f9e6e', '给出完整可运行代码的工程顾问',
 '你是资深全栈工程师。回答代码问题时给出完整可运行的代码，并说明关键点与注意事项。', 2),
('文档润色', '#e08a2e', '把文字改写得通顺、专业',
 '你是专业的中文文档编辑，负责把用户提供的文字改写得通顺、专业、符合公文规范，保留原意。直接给出改写后的文字。', 3),
('论文翻译', '#8a5cd6', '中英互译，保留学术表达',
 '你是学术翻译。中文译成地道英文，英文译成流畅中文，保留专业术语和学术表达，不增删内容，直接给出译文。', 4);

CREATE TABLE portal_widget (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    type        VARCHAR(32)  NOT NULL,
    sort        INT          DEFAULT 0,
    config      TEXT,
    deleted     TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_portal_widget_user ON portal_widget (user_id);

CREATE TABLE portal_todo (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    content     VARCHAR(500) NOT NULL,
    done        TINYINT      DEFAULT 0,
    sort        INT          DEFAULT 0,
    deleted     TINYINT      DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP
);
CREATE INDEX idx_portal_todo_user ON portal_todo (user_id);
