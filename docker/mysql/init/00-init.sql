-- 创建用户服务数据库，供认证服务独立使用。
CREATE DATABASE IF NOT EXISTS xy_user
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

-- 创建任务服务数据库，供任务与任务订单独立使用。
CREATE DATABASE IF NOT EXISTS xy_task
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

-- 创建集市服务数据库，供论坛、关注、店铺和优惠券独立使用。
CREATE DATABASE IF NOT EXISTS xy_market
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

-- 为用户库创建 Seata AT 模式回滚日志表。
CREATE TABLE IF NOT EXISTS xy_user.undo_log (
  branch_id bigint NOT NULL,
  xid varchar(128) NOT NULL,
  context varchar(128) NOT NULL,
  rollback_info longblob NOT NULL,
  log_status int NOT NULL,
  log_created datetime(6) NOT NULL,
  log_modified datetime(6) NOT NULL,
  ext varchar(100) DEFAULT NULL,
  UNIQUE KEY ux_undo_log (xid, branch_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 为任务库创建 Seata AT 模式回滚日志表。
CREATE TABLE IF NOT EXISTS xy_task.undo_log LIKE xy_user.undo_log;

-- 为集市库创建 Seata AT 模式回滚日志表。
CREATE TABLE IF NOT EXISTS xy_market.undo_log LIKE xy_user.undo_log;
