package com.xyjs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 校园论坛帖子实体。
 */
@Data
@Accessors(chain = true)
@TableName("tb_campus_post")
public class CampusPost implements Serializable {

    private static final long serialVersionUID = 1L;

    // 帖子主键由 RedisIdWorker 生成，返回前端时转成字符串，避免 JavaScript 丢失 64 位整数精度
    @JsonSerialize(using = ToStringSerializer.class)
    @TableId(value = "id", type = IdType.INPUT)
    private Long id;
    // 发布者用户 ID
    private Long userId;
    // 分类编码：1打听、2投稿、3校园新闻、4宣传、5失物招领、6话题、7二手闲置
    private Integer category;
    // 帖子标题
    private String title;
    // 帖子正文内容
    private String content;
    // 图片地址，多张用逗号分隔
    private String images;
    // 点赞数
    private Integer likeCount;
    // 评论数
    private Integer commentCount;
    // 状态：1 正常，0 已删除或下架
    private Integer status;
//    幂等键
    private String idempotencyKey;
    // 发布时间
    private LocalDateTime createTime;
    // 最后更新时间
    private LocalDateTime updateTime;

    // 非数据库字段：发布者昵称、头像、当前用户是否点赞
    @TableField(exist = false)
    private String userName;
    @TableField(exist = false)
    private String userIcon;
    @TableField(exist = false)
    private Boolean liked;
}
