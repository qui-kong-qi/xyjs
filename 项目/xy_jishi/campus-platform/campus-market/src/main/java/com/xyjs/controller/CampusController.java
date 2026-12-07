package com.xyjs.controller;

import com.xyjs.dto.CampusCommentCreateDTO;
import com.xyjs.dto.CampusPostCreateDTO;
import com.xyjs.dto.Result;
import com.xyjs.service.ICampusService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;



/**
 * 校园论坛接口：帖子、评论、点赞与热榜。
 */
@RestController
@RequestMapping("/campus")
public class CampusController {

    @Resource
    private ICampusService campusService;

    /**
     * 查询校园论坛的内容分类。
     */
    @GetMapping("/categories")
    public Result categories() {
        return campusService.categories();
    }

    /**
     * 分页查询校园论坛帖子。
     */
    @GetMapping("/post/page")
    public Result posts(@RequestParam(defaultValue = "1") int page,
                        @RequestParam(defaultValue = "10") int pageSize,
                        @RequestParam(required = false) Integer category) {
        return campusService.posts(page, pageSize, category);
    }

    /**
     * 查询当前用户关注的人的帖子动态。
     */
    @GetMapping("/post/follow")
    public Result followedPosts(@RequestParam(defaultValue = "1") int page,
                                @RequestParam(defaultValue = "10") int pageSize) {
        return campusService.followedPosts(page, pageSize);
    }

    /**
     * 查询当天校园论坛热帖。
     */
    @GetMapping("/post/hot")
    public Result hot(@RequestParam(defaultValue = "10") int limit) {
        return campusService.hot(limit);
    }

    /**
     * 查询当前用户发布的论坛帖子。
     */
    @GetMapping("/post/mine")
    public Result myPosts(@RequestParam(defaultValue = "1") int page,
                          @RequestParam(defaultValue = "10") int pageSize) {
        return campusService.myPosts(page, pageSize);
    }

    /**
     * 查询帖子详情及评论。
     */
    @GetMapping("/post/{id}")
    public Result detail(@PathVariable Long id) {
        return campusService.detail(id);
    }

    /**
     * 发布校园论坛帖子。
     * Idempotency-Key 用来识别同一次提交，网络重试不会创建两条帖子。
     */
    @PostMapping("/post")
    public Result createPost(
            @RequestBody CampusPostCreateDTO request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return campusService.createPost(request, idempotencyKey);
    }

    /**
     * 点赞或取消点赞论坛帖子。
     */
    @PostMapping("/post/{id}/like")
    public Result like(@PathVariable Long id) {
        return campusService.toggleLike(id);
    }

    /**
     * 查询帖子评论。
     */
    @GetMapping("/post/{id}/comments")
    public Result comments(@PathVariable Long id) {
        return campusService.comments(id);
    }

    /**
     * 新增帖子评论。
     */
    @PostMapping("/post/{id}/comments")
    public Result addComment(@PathVariable Long id, @RequestBody CampusCommentCreateDTO request) {
        return campusService.addComment(id, request);
    }
}
