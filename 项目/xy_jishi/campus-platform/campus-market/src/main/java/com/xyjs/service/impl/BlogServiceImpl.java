package com.xyjs.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.Blog;
import com.xyjs.entity.Follow;
import com.xyjs.entity.ScrollResult;
import com.xyjs.feign.UserFeignClient;
import com.xyjs.mapper.BlogMapper;
import com.xyjs.service.IBlogService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xyjs.service.IFollowService;

import com.xyjs.utils.SystemConstants;
import com.xyjs.utils.UserHolder;
import org.apache.seata.spring.annotation.GlobalTransactional;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.annotation.Resource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static com.xyjs.utils.RedisConstants.BLOG_IDEMPOTENT_LOCK_KEY;
import static com.xyjs.utils.RedisConstants.POST_BLOG_IDEMPOTENCY_KEY;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class BlogServiceImpl extends ServiceImpl<BlogMapper, Blog> implements IBlogService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private IFollowService followService;
    @Autowired
    private UserFeignClient userFeignClient;
    @Autowired
    private BlogMapper blogMapper;
    @Autowired
    private RedissonClient redissonClient;
    @Resource
    private TransactionTemplate transactionTemplate;

    @GlobalTransactional(rollbackFor = Exception.class)// 分布式事务
    @Override
    public Result queryHotBlog(Integer current) {
        // 根据用户查询
        Page<Blog> page = this.query()
                .orderByDesc("liked")
                .page(new Page<>(current, SystemConstants.MAX_PAGE_SIZE));
        // 获取当前页数据
        List<Blog> records = page.getRecords();
        // 查询用户
        records.forEach(blog -> {
            queryByUser(blog);
            //查询blog是否被当前用户点赞
            isBlogLiked(blog.getId(), blog);
        });
        return Result.ok(records);
    }

    /**
     * 查询指定店铺下的探店笔记。
     */
    @GlobalTransactional(rollbackFor = Exception.class)// 分布式事务
    @Override
    public Result queryBlogsByShop(Long shopId, Integer current) {
        Page<Blog> page = query()
                .eq("shop_id", shopId)
                .orderByDesc("liked")
                .page(new Page<>(current, SystemConstants.MAX_PAGE_SIZE));
        List<Blog> records = page.getRecords();
        records.forEach(blog -> {
            queryByUser(blog);
            isBlogLiked(blog.getId(), blog);
        });
        return Result.ok(records);
    }

    //点赞
    @Override
    public Result likeBlog(Long id) {
        // 获取当前用户ID
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.ok();
        }
        Long userId = user.getId();
        String key = "blog:liked:" + id;
        //查询当前用户是否已经点赞
        Double score = stringRedisTemplate.opsForZSet().score(key, userId.toString());
        if (score == null) {
            //如果未点赞，则点赞数据库+1
            boolean update1 = update().setSql("liked = liked + 1").eq("id", id).update();
            //Redis添加到set集合
            if (update1) {
                stringRedisTemplate.opsForZSet().add(key, userId.toString(), System.currentTimeMillis());
            }
            return Result.ok();

        } else {
            //如果已经点赞，则取消点赞数据库-1
            boolean update2 = update().setSql("liked = liked - 1").eq("id", id).update();
            //Redis删掉set集合
            if (update2) {
                stringRedisTemplate.opsForZSet().remove(key, userId.toString());
            }
            return Result.ok();
        }

    }

    //查询点赞用户
    @GlobalTransactional(rollbackFor = Exception.class)// 分布式事务
    @Override
    public Result queryBlogLikes(Long id) {
        //获取博客ID
        String key = "blog:liked:" + id;
        //根据id查询点赞的用户ID
        Set<String> set = stringRedisTemplate.opsForZSet().range(key, 0, -1);
        if (set == null || set.isEmpty()) {
            return Result.ok();
        }
        List<UserDTO> userDTOList = new ArrayList<>();
        //根据用户ID查询用户
        for (String s : set) {
            Long userId = Long.valueOf(s);
            Result<UserDTO> result = userFeignClient.getUser(userId);
            UserDTO user = result == null ? null : result.getData();
            // 用户已注销或用户服务不可用时跳过，不影响其他点赞用户展示
            if (user == null) {
                continue;
            }
            userDTOList.add(BeanUtil.copyProperties(user, UserDTO.class));
        }
        return Result.ok(userDTOList);
    }

    //发布探店笔记
    @Override
    public Result saveBlog(Blog blog, String idempotencyKey) throws InterruptedException {
        //获取当前用户id
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        Long userId = user.getId();
        // 验证幂等键格式
        if (StrUtil.isBlank(idempotencyKey) || !idempotencyKey.trim().matches("[A-Za-z0-9_-]{1,128}")) {
            return Result.fail("幂等键格式错误");
        }
        String key = idempotencyKey.trim();
        String cacheKey = POST_BLOG_IDEMPOTENCY_KEY + userId + ":" + key;
        String cachedBlogId = stringRedisTemplate.opsForValue().get(cacheKey);
        if (cachedBlogId != null) {
            Long existingId = Long.valueOf(cachedBlogId);
            if (this.getById(existingId) != null) {
                // 统一返回笔记 ID，避免首次返回 Long、重试返回 Blog 对象
                return Result.ok(existingId);
            }
            // 删除失效缓存
            stringRedisTemplate.delete(cacheKey);
        }
        String lockKey = BLOG_IDEMPOTENT_LOCK_KEY + userId + ":" + key;
        RLock lock = redissonClient.getLock(lockKey);
        boolean isLocked = lock.tryLock(3, TimeUnit.SECONDS);
        if (!isLocked) {
            return Result.fail("请求处理中，请勿重复发布");
        }
        try {
            String again = stringRedisTemplate.opsForValue().get(cacheKey);
            if (again != null) {
                Long existingId = Long.valueOf(again);
                if (this.getById(existingId) != null) {
                    return Result.ok(existingId);
                }
                stringRedisTemplate.delete(cacheKey);
            }
            blog.setUserId(userId);
            blog.setIdempotentKey(key);
            // 编程式事务保证笔记落库提交后，再回填幂等缓存与推送粉丝
            Blog savedBlog;
            try {
                savedBlog = transactionTemplate.execute(status -> {
                    boolean save = save(blog);
                    if (!save) {
                        status.setRollbackOnly();
                        return null;
                    }
                    return blog;
                });
            } catch (DuplicateKeyException e) {
                // 缓存过期或并发穿透时，按 (user_id, idempotency_key) 唯一索引兜底回查
                Blog existing = blogMapper.selectOne(new QueryWrapper<Blog>()
                        .eq("user_id", userId)
                        .eq("idempotency_key", key));
                if (existing != null) {
                    stringRedisTemplate.opsForValue().set(cacheKey, existing.getId().toString(), 30, TimeUnit.SECONDS);
                    return Result.ok(existing.getId());
                }
                throw e;
            }
            if (savedBlog == null) {
                return Result.fail("保存失败");
            }
            // 事务提交后再回填幂等结果（保存笔记 ID，并移出粉丝推送循环）
            stringRedisTemplate.opsForValue().set(cacheKey, savedBlog.getId().toString(), 30, TimeUnit.SECONDS);
            // 保存成功，查询当前用户粉丝 id
            List<Follow> fans = followService.query().eq("follow_user_id", userId).list();
            if (fans != null) {
                for (Follow follow : fans) {
                    Long fanId = follow.getUserId();
                    String feedKey = "feed:" + fanId;
                    stringRedisTemplate.opsForZSet().add(feedKey, savedBlog.getId().toString(), System.currentTimeMillis());
                }
            }
            return Result.ok(savedBlog.getId());
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    //查询关注的用户博客
    @GlobalTransactional(rollbackFor = Exception.class)// 分布式事务
    @Override
    public Result queryBlogOfFollow(Long lastId, Integer offset) {
        //获取登录id
        Long userId = UserHolder.getUser().getId();
        String key = "feed:" + userId;
        if (lastId == null) {
            lastId = System.currentTimeMillis();
        }
        //查询收件箱
        Set<ZSetOperations.TypedTuple<String>> typedTuples = stringRedisTemplate.opsForZSet()
                //按分数倒序排列范围并包含分数
                .reverseRangeByScoreWithScores(key, 0, lastId, offset, 2);
        //判断是否为空
        if (typedTuples == null || typedTuples.isEmpty()) {
            return Result.ok();
        }
        List<Long> list = new ArrayList<>(typedTuples.size());
        long minTime = 0;
        Integer os = 1;
        //获取最小分数lastId，和偏移值offset
        for (ZSetOperations.TypedTuple<String> typedTuple : typedTuples) {
            String blogId = typedTuple.getValue();
            list.add(Long.valueOf(blogId));
            if (Long.valueOf(blogId) != minTime) {
                minTime = typedTuple.getScore().longValue();
            } else {
                os++;
            }
        }
        //根据blogId查询blog
        String idStr = StrUtil.join(",", list);
        List<Blog> blogs = this.query().in("id", list).last("order by field(id," + idStr + ")").list();
        for (Blog blog : blogs) {
            queryByUser(blog);
            isBlogLiked(blog.getId(), blog);
        }
        //封装
        ScrollResult scrollResult = new ScrollResult();
        scrollResult.setList(blogs);
        scrollResult.setOffset(os);
        scrollResult.setMinTime(minTime);
        return Result.ok(scrollResult);
    }

    //查询博客详情
    @GlobalTransactional(rollbackFor = Exception.class)// 分布式事务
    @Override
    public Result queryBlogById(Long id) {
        Blog blog = this.getById(id);
        if (blog == null) {
            return Result.fail("博客不存在");
        }
        queryByUser(blog);
        //查询blog是否被当前用户点赞
        isBlogLiked(id, blog);
        return Result.ok(blog);
    }

    private void isBlogLiked(Long id, Blog blog) {
        UserDTO user = UserHolder.getUser();
        // 未登录（如首页热门笔记）时无需查询点赞状态
        if (user == null) {
            blog.setIsLike(false);
            return;
        }
        Double score = stringRedisTemplate.opsForZSet().score("blog:liked:" + id, user.getId().toString());
        blog.setIsLike(score != null);
    }

    /**
     * 填充博客作者昵称、头像。
     * 作者信息来自用户服务，调用失败或用户已注销时降级为默认值，避免整个列表返回 500。
     */
    private void queryByUser(Blog blog) {
        Long userId = blog.getUserId();
        Result<UserDTO> result = userFeignClient.getUser(userId);
        UserDTO user = result == null ? null : result.getData();
        if (user == null) {
            blog.setName("校园用户");
            blog.setIcon(null);
            return;
        }
        blog.setName(StrUtil.blankToDefault(user.getNickName(), "校园用户"));
        blog.setIcon(user.getIcon());
    }


}
