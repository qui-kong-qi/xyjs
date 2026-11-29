-- 把旧版字符串状态迁移成截图要求的数值状态。
-- 可以先重复执行更新语句；字段最终统一为 tinyint。

UPDATE `tb_task`
SET `status` = CASE CAST(`status` AS CHAR)
    WHEN 'WAITING' THEN '0'
    WHEN 'IN_PROGRESS' THEN '1'
    WHEN 'COMPLETED' THEN '2'
    WHEN 'CANCELLED' THEN '3'
    WHEN 'VERIFYING' THEN '4'
    WHEN '0' THEN '0'
    WHEN '1' THEN '1'
    WHEN '2' THEN '2'
    WHEN '3' THEN '3'
    WHEN '4' THEN '4'
    ELSE '0'
END;

ALTER TABLE `tb_task`
MODIFY COLUMN `status` tinyint NOT NULL DEFAULT 0
COMMENT '任务状态：0待领取，1进行中，2已完成，3已取消，4核验中';

UPDATE `tb_task_order`
SET `status` = CASE CAST(`status` AS CHAR)
    WHEN 'IN_PROGRESS' THEN '1'
    WHEN 'COMPLETED' THEN '2'
    WHEN 'CANCELLED' THEN '3'
    WHEN 'VERIFYING' THEN '4'
    WHEN '1' THEN '1'
    WHEN '2' THEN '2'
    WHEN '3' THEN '3'
    WHEN '4' THEN '4'
    ELSE '1'
END;

ALTER TABLE `tb_task_order`
MODIFY COLUMN `status` tinyint NOT NULL DEFAULT 1
COMMENT '订单状态：1进行中，2已完成，3已取消，4核验中';
