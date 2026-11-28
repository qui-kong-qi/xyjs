package com.xyjs.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 发布校园论坛帖子请求：分类、标题、内容、图片。
 */
@Data
public class CampusPostCreateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer category;
    private String title;
    private String content;
    private String images;
}
