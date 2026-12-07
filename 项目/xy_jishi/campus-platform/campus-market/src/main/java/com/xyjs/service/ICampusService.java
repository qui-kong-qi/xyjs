package com.xyjs.service;

import com.xyjs.dto.CampusCommentCreateDTO;
import com.xyjs.dto.CampusPostCreateDTO;
import com.xyjs.dto.Result;

/**
 * 校园论坛服务接口。
 */
public interface ICampusService {

    /**
     * 查询所有帖子分类
     */
    Result categories();

    /**
     * 分页查询公开帖子
     */
    Result posts(int page, int pageSize, Integer category);

    /**
     * 查询关注用户的校园动态
     */
    Result followedPosts(int page, int pageSize);

    /**
     * 查询当日热榜
     */
    Result hot(int limit);

    /**
     * 查询当前用户发布的帖子
     */
    Result myPosts(int page, int pageSize);

    /**
     * 查询帖子详情及评论
     */
    Result detail(Long postId);

    /**
     * 发布帖子并推送到粉丝动态
     */
    Result createPost(CampusPostCreateDTO request, String idempotencyKey);

    /**
     * 点赞或取消点赞
     */
    Result toggleLike(Long postId);

    /**
     * 查询帖子评论列表
     */
    Result comments(Long postId);

    /**
     * 发表评论
     */
    Result addComment(Long postId, CampusCommentCreateDTO request);
}
