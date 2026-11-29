-- 已存在 tb_task 的数据库执行一次。
-- 默认把历史任务的进行时间设置为 30 分钟。
ALTER TABLE `tb_task`
ADD COLUMN `duration_minutes` tinyint NOT NULL DEFAULT 30
COMMENT '领取后的进行时间，10-60分钟'
AFTER `deadline`;
