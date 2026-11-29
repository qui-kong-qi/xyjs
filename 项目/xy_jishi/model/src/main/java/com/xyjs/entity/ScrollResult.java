package com.xyjs.entity;

import lombok.Data;

import java.util.List;
/**
 * 滚动分页查询结果。
 */
@Data
public class ScrollResult {
    // 列表
    private List<?> list;
    //最小时间
    private Long minTime;
    // 偏移量
    private Integer offset;
}
