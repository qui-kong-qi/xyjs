-- 已经执行过旧版 task.sql 的数据库，只需要执行一次本文件。
-- 旧字段 worker_id、claim_token、claim_time、lease_expire_time、version
-- 保留在数据库中不会影响新代码，任务领取人改由 tb_task_order 记录。
CREATE TABLE IF NOT EXISTS `tb_task_order` (
  `id` bigint NOT NULL COMMENT '任务订单ID',
  `task_id` bigint NOT NULL COMMENT '任务ID',
  `user_id` bigint NOT NULL COMMENT '领取人ID',
  `status` tinyint NOT NULL DEFAULT 1 COMMENT '订单状态：1进行中，2已完成，3已取消，4核验中',
  `idempotency_key` varchar(128) DEFAULT NULL COMMENT '领取幂等键',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_task_order_task_user` (`task_id`, `user_id`),
  KEY `idx_task_order_user_status` (`user_id`, `status`),
  UNIQUE KEY `uk_task_order_task_user_idempotency` (`task_id`, `user_id`, `idempotency_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='任务领取订单';
