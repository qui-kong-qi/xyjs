package com.xyjs.dto;

import lombok.Data;

import java.util.List;

/**
 * 基于时间戳的滚动分页结果。
 */
@Data
public class ScrollResult {
    private List<?> list;
    private Long minTime;
    private Integer offset;
}
