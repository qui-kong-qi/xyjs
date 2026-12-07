package com.xyjs.controller;

import com.xyjs.dto.Result;
import com.xyjs.service.IFollowService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户关注与公开主页接口。
 */
@RestController
@RequestMapping("/follow")
public class FollowController {

    @Resource
    private IFollowService followService;

    /** 关注或取消关注 */
    @PutMapping("/{id}/{isFollow}")
    public Result follow(@PathVariable("id") Long targetUserId,
                         @PathVariable("isFollow") Boolean isFollow) {
        return followService.follow(targetUserId, isFollow);
    }

    /** 判断当前用户是否关注目标用户 */
    @GetMapping("/or/not/{id}")
    public Result isFollow(@PathVariable("id") Long targetUserId) {
        return followService.isFollow(targetUserId);
    }

    /** 查询当前用户关注的人 */
    @GetMapping("/following")
    public Result followingUsers() {
        return followService.followingUsers();
    }

    /** 供任务服务内部查询指定用户的关注 ID 列表，服务间调用无需登录态 */
    @GetMapping("/internal/following/{id}")
    public Result<List<Long>> followingIds(@PathVariable("id") Long userId) {
        return Result.ok(followService.followingIds(userId));
    }

    /** 查询目标用户公开资料、互关状态和共同关注 */
    @GetMapping("/profile/{id}")
    public Result publicProfile(@PathVariable("id") Long targetUserId) {
        return followService.publicProfile(targetUserId);
    }

    /** 查询双方共同关注的人 */
    @GetMapping("/common/{id}")
    public Result commonFollows(@PathVariable("id") Long targetUserId) {
        return followService.commonFollows(targetUserId);
    }
}
