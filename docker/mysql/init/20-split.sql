-- 复制用户正式表结构，数据迁移与后续建表都以该结构为准。
CREATE TABLE IF NOT EXISTS xy_user.tb_user LIKE xyjs_base.tb_user;
CREATE TABLE IF NOT EXISTS xy_user.tb_user_info LIKE xyjs_base.tb_user_info;

-- 把用户数据复制到独立用户库，IGNORE 允许重复执行。
INSERT IGNORE INTO xy_user.tb_user SELECT * FROM xyjs_base.tb_user;
INSERT IGNORE INTO xy_user.tb_user_info SELECT * FROM xyjs_base.tb_user_info;

-- 复制任务与任务订单结构，避免任务服务跨库读取。
CREATE TABLE IF NOT EXISTS xy_task.tb_task LIKE xyjs_base.tb_task;
CREATE TABLE IF NOT EXISTS xy_task.tb_task_order LIKE xyjs_base.tb_task_order;

-- 创建任务状态流转日志表，用于记录任务操作轨迹。
CREATE TABLE IF NOT EXISTS xy_task.tb_task_event (
  id bigint NOT NULL AUTO_INCREMENT,
  task_id bigint NOT NULL,
  event_type varchar(40) NOT NULL,
  from_status varchar(20) DEFAULT NULL,
  to_status varchar(20) DEFAULT NULL,
  operator_id bigint DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_task_event_task (task_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 把任务数据复制到独立任务库。
INSERT IGNORE INTO xy_task.tb_task SELECT * FROM xyjs_base.tb_task;
INSERT IGNORE INTO xy_task.tb_task_order SELECT * FROM xyjs_base.tb_task_order;

-- 复制论坛、关注、店铺和优惠券相关表结构。
CREATE TABLE IF NOT EXISTS xy_market.tb_blog LIKE xyjs_base.tb_blog;
CREATE TABLE IF NOT EXISTS xy_market.tb_blog_comments LIKE xyjs_base.tb_blog_comments;
CREATE TABLE IF NOT EXISTS xy_market.tb_campus_comment LIKE xyjs_base.tb_campus_comment;
CREATE TABLE IF NOT EXISTS xy_market.tb_campus_post LIKE xyjs_base.tb_campus_post;
CREATE TABLE IF NOT EXISTS xy_market.tb_follow LIKE xyjs_base.tb_follow;
CREATE TABLE IF NOT EXISTS xy_market.tb_seckill_voucher LIKE xyjs_base.tb_seckill_voucher;
CREATE TABLE IF NOT EXISTS xy_market.tb_shop LIKE xyjs_base.tb_shop;
CREATE TABLE IF NOT EXISTS xy_market.tb_shop_type LIKE xyjs_base.tb_shop_type;
CREATE TABLE IF NOT EXISTS xy_market.tb_voucher LIKE xyjs_base.tb_voucher;
CREATE TABLE IF NOT EXISTS xy_market.tb_voucher_order LIKE xyjs_base.tb_voucher_order;

-- 创建校园帖子点赞关系表，避免同一用户重复点赞同一帖子。
CREATE TABLE IF NOT EXISTS xy_market.tb_campus_post_like (
  id bigint NOT NULL AUTO_INCREMENT,
  post_id bigint NOT NULL,
  user_id bigint NOT NULL,
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_campus_post_user (post_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 把论坛、关注、店铺和优惠券数据复制到集市区。
INSERT IGNORE INTO xy_market.tb_blog SELECT * FROM xyjs_base.tb_blog;
INSERT IGNORE INTO xy_market.tb_blog_comments SELECT * FROM xyjs_base.tb_blog_comments;
INSERT IGNORE INTO xy_market.tb_campus_comment SELECT * FROM xyjs_base.tb_campus_comment;
INSERT IGNORE INTO xy_market.tb_campus_post SELECT * FROM xyjs_base.tb_campus_post;
INSERT IGNORE INTO xy_market.tb_follow SELECT * FROM xyjs_base.tb_follow;
INSERT IGNORE INTO xy_market.tb_seckill_voucher SELECT * FROM xyjs_base.tb_seckill_voucher;
INSERT IGNORE INTO xy_market.tb_shop SELECT * FROM xyjs_base.tb_shop;
INSERT IGNORE INTO xy_market.tb_shop_type SELECT * FROM xyjs_base.tb_shop_type;
INSERT IGNORE INTO xy_market.tb_voucher SELECT * FROM xyjs_base.tb_voucher;
INSERT IGNORE INTO xy_market.tb_voucher_order SELECT * FROM xyjs_base.tb_voucher_order;
