-- 探店笔记发布幂等字段。
-- 旧笔记允许该字段为空；同一用户使用相同幂等键时只能保存一篇笔记。
ALTER TABLE `tb_blog`
    ADD COLUMN `idempotency_key` varchar(128) NULL COMMENT '发布幂等键' AFTER `content`,
    ADD UNIQUE KEY `uk_blog_user_idempotency` (`user_id`, `idempotency_key`);
