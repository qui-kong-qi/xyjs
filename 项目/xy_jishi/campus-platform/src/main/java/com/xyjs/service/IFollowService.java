package com.xyjs.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xyjs.dto.Result;
import com.xyjs.entity.Follow;

import java.util.List;

/**
 * 用户关注服务。
 */
public interface IFollowService extends IService<Follow> {

    /**
     * 关注或取消关注
     */
    Result follow(Long targetUserId, Boolean isFollow);

    /**
     * 判断是否关注某个用户
     */
    Result isFollow(Long targetUserId);

    /**
     * 查询当前用户关注的人
     */
    Result followingUsers();

    /**
     * 查询用户公开资料、互关状态和共同关注
     */
    Result publicProfile(Long targetUserId);

    /**
     * 查询双方共同关注的人
     */
    Result commonFollows(Long targetUserId);

    /**
     * 供校园论坛和任务模块读取当前用户的关注用户 ID
     */
    List<Long> followingIds(Long userId);
}
