-- 修正种子数据中的示例应用地址（仅在地址仍为旧值时更新，不影响用户已修改的数据）

UPDATE portal_app SET url = 'https://qianwen.aliyun.com/' WHERE url = 'tongyi.aliyun.com';
