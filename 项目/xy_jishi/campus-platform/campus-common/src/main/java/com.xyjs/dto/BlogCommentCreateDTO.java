package com.xyjs.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 新增探店笔记评论请求。
 */
@Data
public class BlogCommentCreateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String content;
}
