-- 把旧版字符串分类迁移成数字分类。
-- 1打听、2投稿、3校园新闻、4宣传、5失物招领、6话题、7二手闲置

UPDATE `tb_campus_post`
SET `category` = CASE CAST(`category` AS CHAR)
    WHEN 'ASK' THEN '1'
    WHEN 'SUBMIT' THEN '2'
    WHEN 'NEWS' THEN '3'
    WHEN 'PROMO' THEN '4'
    WHEN 'LOST_FOUND' THEN '5'
    WHEN 'TOPIC' THEN '6'
    WHEN 'SECOND_HAND' THEN '7'
    WHEN '1' THEN '1'
    WHEN '2' THEN '2'
    WHEN '3' THEN '3'
    WHEN '4' THEN '4'
    WHEN '5' THEN '5'
    WHEN '6' THEN '6'
    WHEN '7' THEN '7'
    ELSE '6'
END;

ALTER TABLE `tb_campus_post`
MODIFY COLUMN `category` tinyint UNSIGNED NOT NULL
COMMENT '1打听、2投稿、3校园新闻、4宣传、5失物招领、6话题、7二手闲置';
