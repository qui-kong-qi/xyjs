CREATE TABLE IF NOT EXISTS `tb_campus_post` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `category` tinyint UNSIGNED NOT NULL COMMENT '1打听、2投稿、3校园新闻、4宣传、5失物招领、6话题、7二手闲置',
  `title` varchar(160) NOT NULL,
  `content` text NOT NULL,
  `images` varchar(2048) DEFAULT NULL,
  `like_count` int NOT NULL DEFAULT 0,
  `comment_count` int NOT NULL DEFAULT 0,
  `status` tinyint NOT NULL DEFAULT 1,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_campus_category_time` (`category`, `create_time`),
  KEY `idx_campus_hot` (`status`, `like_count`, `comment_count`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='校园论坛内容';

CREATE TABLE IF NOT EXISTS `tb_campus_comment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `content` varchar(1000) NOT NULL,
  `status` tinyint NOT NULL DEFAULT 1,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_campus_comment_post` (`post_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='校园论坛评论';

UPDATE `tb_campus_post`
SET `title` = '周末图书馆开放到几点？',
    `content` = '想约同学一起复习，不确定周末闭馆时间，有知道的同学吗？'
WHERE `id` = 1;

UPDATE `tb_campus_post`
SET `title` = '在三教捡到一张校园卡',
    `content` = '卡面姓名尾字是“然”，请失主描述完整信息后联系。'
WHERE `id` = 2;

UPDATE `tb_campus_post`
SET `title` = '出一台九成新显示器',
    `content` = '24 英寸 1080P，宿舍自提，价格可小刀。'
WHERE `id` = 3;

INSERT INTO `tb_campus_post` (`user_id`, `category`, `title`, `content`, `images`, `like_count`, `comment_count`, `status`, `create_time`, `update_time`)
SELECT 1, 1, '周末图书馆开放到几点？', '想约同学一起复习，不确定周末闭馆时间，有知道的同学吗？', NULL, 12, 3, 1, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM `tb_campus_post` WHERE `title` = '周末图书馆开放到几点？');

INSERT INTO `tb_campus_post` (`user_id`, `category`, `title`, `content`, `images`, `like_count`, `comment_count`, `status`, `create_time`, `update_time`)
SELECT 1, 5, '在三教捡到一张校园卡', '卡面姓名尾字是“然”，请失主描述完整信息后联系。', NULL, 8, 1, 1, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM `tb_campus_post` WHERE `title` = '在三教捡到一张校园卡');

INSERT INTO `tb_campus_post` (`user_id`, `category`, `title`, `content`, `images`, `like_count`, `comment_count`, `status`, `create_time`, `update_time`)
SELECT 1, 7, '出一台九成新显示器', '24 英寸 1080P，宿舍自提，价格可小刀。', NULL, 6, 0, 1, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM `tb_campus_post` WHERE `title` = '出一台九成新显示器');
