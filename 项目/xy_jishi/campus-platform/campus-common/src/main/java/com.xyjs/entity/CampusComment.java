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
 * 校园论坛评论实体。
 */
@Data
@Accessors(chain = true)
@TableName("tb_campus_comment")
public class CampusComment implements Serializable {

    private static final long serialVersionUID = 1L;

    // 评论主键由 RedisIdWorker 生成，返回前端时转成字符串，避免 JavaScript 丢失精度
    @JsonSerialize(using = ToStringSerializer.class)
    @TableId(value = "id", type = IdType.INPUT)
    private Long id;
    // 所属帖子 ID 同样是 64 位整数，返回前端时必须序列化为字符串
    @JsonSerialize(using = ToStringSerializer.class)
    private Long postId;
    // 评论者用户 ID
    private Long userId;
    // 评论内容
    private String content;
    // 状态：1 正常，0 已删除
    private Integer status;
    // 评论时间
    private LocalDateTime createTime;

    // 非数据库字段：发布者昵称、头像
    @TableField(exist = false)
    private String userName;
    @TableField(exist = false)
    private String userIcon;
}
