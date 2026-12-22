-- 一键启动：应用关联的启动方案（JSON，列出需要启动的本机服务，仅管理员可配置）

ALTER TABLE portal_app ADD COLUMN launch_config CLOB;
