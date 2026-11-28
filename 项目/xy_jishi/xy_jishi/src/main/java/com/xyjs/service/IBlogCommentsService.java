package com.xyjs.service;

import com.xyjs.entity.BlogComments;
import com.baomidou.mybatisplus.extension.service.IService;
import com.xyjs.dto.BlogCommentCreateDTO;
import com.xyjs.dto.Result;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
public interface IBlogCommentsService extends IService<BlogComments> {

    Result queryByBlogId(Long blogId);

    Result addComment(Long blogId, BlogCommentCreateDTO request);
}
