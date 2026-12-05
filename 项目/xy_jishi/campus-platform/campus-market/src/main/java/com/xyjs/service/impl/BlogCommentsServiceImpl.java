package com.xyjs.service.impl;

import com.xyjs.entity.BlogComments;
import com.xyjs.entity.Blog;
import com.xyjs.dto.BlogCommentCreateDTO;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.feign.UserFeignClient;
import com.xyjs.mapper.BlogMapper;
import com.xyjs.mapper.BlogCommentsMapper;

import com.xyjs.service.IBlogCommentsService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.xyjs.utils.UserHolder;
import org.apache.seata.spring.annotation.GlobalTransactional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class BlogCommentsServiceImpl extends ServiceImpl<BlogCommentsMapper, BlogComments> implements IBlogCommentsService {
    // 用户信息远程调用
    @Resource
    private UserFeignClient userFeignClient;
    @Resource
    private BlogMapper blogMapper;

    /**
     * 查询某条探店笔记下的正常评论。
     */
    @GlobalTransactional(rollbackFor = Exception.class)// 分布式事务
    @Override
    public Result queryByBlogId(Long blogId) {
        List<BlogComments> comments = list(new LambdaQueryWrapper<BlogComments>()
                .eq(BlogComments::getBlogId, blogId)
                .eq(BlogComments::getStatus, false)
                .orderByAsc(BlogComments::getCreateTime));
        comments.forEach(this::fillUser);
        return Result.ok(comments);
    }

    /**
     * 新增探店笔记评论并同步更新笔记评论数。
     */
    @GlobalTransactional(rollbackFor = Exception.class)// 分布式事务
    @Override
    @Transactional
    public Result addComment(Long blogId, BlogCommentCreateDTO request) {
        if (request == null || !StringUtils.hasText(request.getContent())) {
            return Result.fail("评论内容不能为空");
        }
        Blog blog = blogMapper.selectById(blogId);
        if (blog == null) {
            return Result.fail("探店笔记不存在");
        }
        UserDTO user = UserHolder.getUser();
        BlogComments comment = new BlogComments()
                .setBlogId(blogId)
                .setUserId(user.getId())
                .setParentId(0L)
                .setAnswerId(0L)
                .setContent(request.getContent().trim())
                .setLiked(0)
                .setStatus(false)
                .setCreateTime(LocalDateTime.now())
                .setUpdateTime(LocalDateTime.now());
        save(comment);
        blog.setComments((blog.getComments() == null ? 0 : blog.getComments()) + 1);
        blogMapper.updateById(blog);
        fillUser(comment);
        return Result.ok(comment);
    }

    // 填充用户信息
    private void fillUser(BlogComments comment) {
        Result<UserDTO> result = userFeignClient.getUser(comment.getUserId());
        UserDTO user = result == null ? null : result.getData();
        comment.setUserName(user == null || !StringUtils.hasText(user.getNickName()) ? "校园用户" : user.getNickName());
        comment.setUserIcon(user == null ? null : user.getIcon());
    }
}
