package com.xyjs.controller;


import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xyjs.dto.BlogCommentCreateDTO;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.Blog;
import com.xyjs.service.IBlogService;
import com.xyjs.service.IBlogCommentsService;



import com.xyjs.utils.SystemConstants;
import com.xyjs.utils.UserHolder;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * <p>
 * 博客控制器
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/blog")
public class BlogController {

    @Resource
    private IBlogService blogService;
    @Resource
    private IBlogCommentsService blogCommentsService;

    // 发布探店笔记
    @PostMapping
    public Result saveBlog(@RequestBody Blog blog,
                           @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey)
            throws InterruptedException {
        return blogService.saveBlog(blog, idempotencyKey);
    }

    // 点赞笔记
    @PutMapping("/like/{id}")
    public Result likeBlog(@PathVariable("id") Long id) {
        // 修改点赞数量
        return blogService.likeBlog(id);
    }

    // 分页查询我的笔记
    @GetMapping("/of/me")
    public Result queryMyBlog(@RequestParam(value = "current", defaultValue = "1") Integer current) {
        // 获取登录用户
        UserDTO user = UserHolder.getUser();
        // 根据用户查询
        Page<Blog> page = blogService.query()
                .eq("user_id", user.getId()).page(new Page<>(current, SystemConstants.MAX_PAGE_SIZE));
        // 获取当前页数据
        List<Blog> records = page.getRecords();
        return Result.ok(records);
    }

    // 查询热门博文
    @GetMapping("/hot")
    public Result queryHotBlog(@RequestParam(value = "current", defaultValue = "1") Integer current) {
        Result result = blogService.queryHotBlog(current);
        return result;
    }
    // 根据id查询博客详细
    @GetMapping("/{id}")
    public Result queryBlogById(@PathVariable("id") Long id) {
        Result result = blogService.queryBlogById(id);
        return result;
    }
    // 根据id查询点赞
    @GetMapping("/likes/{id}")
    public Result queryBlogLikes(@PathVariable("id") Long id) {
        Result result = blogService.queryBlogLikes(id);
        return result;
    }
    //根据用户查询用户博客
    @GetMapping("/of/user")
    public Result queryBlogOfUser(@RequestParam(value = "current", defaultValue = "1") Integer current,
                                  @RequestParam("id") Long id) {

        Page<Blog> page = blogService.query()
                .eq("user_id", id).page(new Page<>(current, SystemConstants.MAX_PAGE_SIZE));
        // 获取当前页数据
        List<Blog> records = page.getRecords();
        return Result.ok(records);
    }
    // 滚动分页查询关注用户的笔记
    @GetMapping("/of/follow")
    public Result queryBlogOfFollow(Long lastId, @RequestParam(value = "offset", defaultValue = "0") Integer offset) {
        return blogService.queryBlogOfFollow(lastId, offset);

    }

    /**
     * 查询指定店铺的探店笔记。
     */
    @GetMapping("/of/shop")
    public Result queryBlogOfShop(@RequestParam Long shopId,
                                  @RequestParam(defaultValue = "1") Integer current) {
        return blogService.queryBlogsByShop(shopId, current);
    }

    /**
     * 查询探店笔记评论。
     */
    @GetMapping("/{id}/comments")
    public Result queryBlogComments(@PathVariable Long id) {
        return blogCommentsService.queryByBlogId(id);
    }

    /**
     * 新增探店笔记评论。
     */
    @PostMapping("/{id}/comments")
    public Result addBlogComment(@PathVariable Long id, @RequestBody BlogCommentCreateDTO request) {
        return blogCommentsService.addComment(id, request);
    }
}
