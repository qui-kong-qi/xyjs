-- 优惠券秒杀、任务发布与任务领取幂等字段及唯一索引迁移脚本。
-- 已执行过旧版建表语句的数据库，执行本脚本一次即可；旧数据允许 idempotency_key 为 NULL。

ALTER TABLE `tb_voucher_order`
    ADD COLUMN `idempotency_key` varchar(128) NULL COMMENT '下单幂等键' AFTER `status`,
    ADD UNIQUE KEY `uk_voucher_order_user_idempotency` (`user_id`, `idempotency_key`);

ALTER TABLE `tb_task`
    ADD COLUMN `idempotency_key` varchar(128) NULL COMMENT '发布幂等键' AFTER `status`,
    ADD UNIQUE KEY `uk_task_publisher_idempotency` (`publisher_id`, `idempotency_key`);

ALTER TABLE `tb_task_order`
    ADD COLUMN `idempotency_key` varchar(128) NULL COMMENT '领取幂等键' AFTER `status`,
    ADD UNIQUE KEY `uk_task_order_task_user_idempotency` (`task_id`, `user_id`, `idempotency_key`);
