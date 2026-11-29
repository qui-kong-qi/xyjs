-- 已经存在 tb_follow 的数据库执行一次。
-- 防止同一用户重复关注同一个人，并加速查询粉丝列表。
ALTER TABLE `tb_follow`
ADD UNIQUE KEY `uk_follow_user` (`user_id`, `follow_user_id`),
ADD KEY `idx_follow_user_id` (`follow_user_id`);
