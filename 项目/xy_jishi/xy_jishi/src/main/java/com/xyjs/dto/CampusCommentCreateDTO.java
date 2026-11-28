package com.xyjs.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 新增校园论坛评论请求。
 */
@Data
public class CampusCommentCreateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String content;
}
