-- 示例数据：分类、应用、模型供应商（密钥留空，需在后台填写）

INSERT INTO portal_category (id, code, name, description, sort) VALUES
 (1, 'ai',      'AI 助手',   '大模型对话与生成工具', 1),
 (2, 'office',  '协同办公',  '文档、邮件、会议与审批', 2),
 (3, 'devops',  '研发运维',  '代码、构建、监控', 3);

INSERT INTO portal_app (category_id, name, url, icon_bg, description, sort) VALUES
 (1, 'DeepSeek',   'https://chat.deepseek.com',  '#4D6BFE', 'DeepSeek 对话', 1),
 (1, '通义千问',    'https://tongyi.aliyun.com', '#615CED', '阿里通义千问', 2),
 (1, 'Kimi',       'https://kimi.moonshot.cn',   '#3A4149', '月之暗面 Kimi', 3),
 (1, '文心一言',    'https://yiyan.baidu.com',   '#4E6EF2', '百度文心一言', 4),
 (2, '企业邮箱',    'https://mail.qq.com',       '#1E9FFF', '统一电子邮件', 1),
 (2, '腾讯文档',    'https://docs.qq.com',       '#2BA471', '在线文档协作', 2),
 (2, '腾讯会议',    'https://meeting.tencent.com','#1A73E8', '视频会议', 3),
 (2, '金数据',      'https://jinshuju.net',       '#F59A23', '表单与流程', 4),
 (3, 'GitLab',     'https://gitlab.com',         '#FC6D26', '代码仓库', 1),
 (3, 'Jenkins',    'https://www.jenkins.io',     '#D33833', '持续集成', 2),
 (3, 'Grafana',    'https://grafana.com',        '#F46800', '监控大盘', 3),
 (3, 'Ollama',     'http://localhost:11434',     '#2A2F37', '本地大模型服务', 4);

INSERT INTO model_provider (code, name, type, base_url, api_key, model_name, is_default, sort, remark) VALUES
 ('deepseek', 'DeepSeek',       'OPENAI_COMPAT', 'https://api.deepseek.com/v1',   '', 'deepseek-chat',      1, 1, 'OpenAI 兼容协议'),
 ('qwen',     '通义千问',       'OPENAI_COMPAT', 'https://dashscope.aliyuncs.com/compatible-mode/v1', '', 'qwen-plus', 0, 2, '阿里云 DashScope 兼容模式'),
 ('zhipu',    '智谱 GLM',       'OPENAI_COMPAT', 'https://open.bigmodel.cn/api/paas/v4', '', 'glm-4-flash', 0, 3, '智谱开放平台'),
 ('ollama',   'Ollama 本地',   'OLLAMA',        'http://localhost:11434',      '', 'llama3.1',          0, 4, '本地部署，原生协议');
