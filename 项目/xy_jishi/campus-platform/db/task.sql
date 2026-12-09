CREATE TABLE IF NOT EXISTS `tb_task` (
  `id` bigint NOT NULL COMMENT '任务ID',
  `publisher_id` bigint NOT NULL COMMENT '发布人ID',
  `title` varchar(120) NOT NULL COMMENT '任务标题',
  `description` varchar(1000) DEFAULT NULL COMMENT '任务描述',
  `type` varchar(32) NOT NULL DEFAULT 'OTHER' COMMENT '任务类型',
  `reward` decimal(10,2) NOT NULL DEFAULT 0.00 COMMENT '报酬',
  `location` varchar(255) DEFAULT NULL COMMENT '任务地点',
  `status` tinyint NOT NULL DEFAULT 0 COMMENT '任务状态：0待领取，1进行中，2已完成，3已取消，4核验中',
  `idempotency_key` varchar(128) DEFAULT NULL COMMENT '发布幂等键',
  `deadline` datetime DEFAULT NULL COMMENT '完成截止时间',
  `duration_minutes` tinyint NOT NULL DEFAULT 30 COMMENT '领取后的进行时间，10-60分钟',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_task_status_deadline` (`status`, `deadline`),
  KEY `idx_task_publisher` (`publisher_id`),
  UNIQUE KEY `uk_task_publisher_idempotency` (`publisher_id`, `idempotency_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='可领取任务';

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

INSERT INTO `tb_task`
(`id`, `publisher_id`, `title`, `description`, `type`, `reward`, `location`,
 `status`, `deadline`, `duration_minutes`, `create_time`, `update_time`)
SELECT 1001, 1, '帮取快递', '两个小包裹，送到 3 号宿舍楼下。',
       'EXPRESS', 8.00, '菜鸟驿站 → 3 号宿舍楼',
       0, DATE_ADD(NOW(), INTERVAL 3 HOUR), 30, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM `tb_task` WHERE `title` = '帮取快递');

INSERT INTO `tb_task`
(`id`, `publisher_id`, `title`, `description`, `type`, `reward`, `location`,
 `status`, `deadline`, `duration_minutes`, `create_time`, `update_time`)
SELECT 1002, 1, '打印课程资料', '打印并装订一份 40 页课程资料。',
       'PRINT', 12.00, '图书馆打印店',
       0, DATE_ADD(NOW(), INTERVAL 1 DAY), 30, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM `tb_task` WHERE `title` = '打印课程资料');
