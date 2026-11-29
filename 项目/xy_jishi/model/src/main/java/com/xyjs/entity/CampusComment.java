package com.xyjs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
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

    // 评论主键，数据库自增
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    // 所属帖子 ID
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
