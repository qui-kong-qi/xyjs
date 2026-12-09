package com.xyjs.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xyjs.entity.CampusPost;
import org.apache.ibatis.annotations.Mapper;

/**
 * 校园论坛帖子 Mapper。
 */
@Mapper
public interface CampusPostMapper extends BaseMapper<CampusPost> {


    CampusPost selectByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);
}
