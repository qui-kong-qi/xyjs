package com.xyjs.service.impl;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xyjs.dto.CampusCommentCreateDTO;
import com.xyjs.dto.CampusPostCreateDTO;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.CampusComment;
import com.xyjs.entity.CampusPost;
import com.xyjs.entity.Follow;
import com.xyjs.feign.UserFeignClient;
import com.xyjs.mapper.CampusCommentMapper;
import com.xyjs.mapper.CampusPostMapper;
import com.xyjs.mapper.FollowMapper;
import com.xyjs.service.ICampusService;
import com.xyjs.service.IFollowService;
import com.xyjs.utils.RedisIdWorker;
import com.xyjs.utils.UserHolder;
import org.apache.seata.spring.annotation.GlobalTransactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static com.xyjs.utils.RedisConstants.*;

/**
 * 校园论坛服务。
 * <p>
 * 帖子、评论和点赞数量保存在 MySQL；
 * 点赞关系、关注动态和每日热榜使用 Redis ZSet。
 */
@Service
public class CampusServiceImpl implements ICampusService {

    /**
     * 论坛分类编码和中文名称
     */
    private static final Map<Integer, String> CATEGORIES = new LinkedHashMap<>();

    // 分类编码：1打听、2投稿、3校园新闻、4宣传、5失物招领、6话题、7二手闲置
    static {
        CATEGORIES.put(1, "打听");
        CATEGORIES.put(2, "投稿");
        CATEGORIES.put(3, "校园新闻");
        CATEGORIES.put(4, "宣传");
        CATEGORIES.put(5, "失物招领");
        CATEGORIES.put(6, "话题");
        CATEGORIES.put(7, "二手闲置");
    }

    @Resource
    private CampusPostMapper postMapper;

    @Resource
    private CampusCommentMapper commentMapper;

    @Resource
    private FollowMapper followMapper;

    @Autowired
    private UserFeignClient userFeignClient;
    @Resource
    private IFollowService followService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedisIdWorker redisIdWorker;

    /**
     * 返回论坛分类。
     */
    @Override
    public Result categories() {
        //查Redis
        String key = "Categories";
        String json = stringRedisTemplate.opsForValue().get(key);
        // 判断 Redis 中是否存在分类数据
        //StringUtils.hasText(json) 意思是判断 json 是否有文本内容，即是否为空或 null
        if (StringUtils.hasText(json)) {

            return Result.ok(JSONUtil.toList(json, Map.class));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<Integer, String> entry : CATEGORIES.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("code", entry.getKey());
            item.put("name", entry.getValue());
            result.add(item);
        }
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(result));
        return Result.ok(result);
    }

    /**
     * 分页查询公开帖子，按发布时间倒序。
     */
    // 状态：1 正常，0 已删除或下架
    // 分类编码：1打听、2投稿、3校园新闻、4宣传、5失物招领、6话题、7二手闲置
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    public Result posts(int page, int pageSize, Integer category) {
        LambdaQueryWrapper<CampusPost> wrapper = new LambdaQueryWrapper<CampusPost>()
                .eq(CampusPost::getStatus, 1);
        if (category != null && category > 0) {
            wrapper.eq(CampusPost::getCategory, category);
        }
        // 按发布时间倒序
        wrapper.orderByDesc(CampusPost::getCreateTime);
        // 分页查询
        Page<CampusPost> result = postMapper.selectPage(
                new Page<>(Math.max(page, 1), Math.min(Math.max(pageSize, 1), 30)),
                wrapper
        );
        // 填充帖子视图
        result.getRecords().forEach(this::fillPostView);
        return Result.okPage(result.getRecords(), result.getTotal());
    }

    /**
     * 查询当前用户关注的人的帖子动态。
     * <p>
     * 点赞和热榜使用 ZSet 保存分数；
     * 关注动态同样用 ZSet 按帖子发布时间排序。
     */
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    public Result followedPosts(int page, int pageSize) {
        Long userId = currentUserId();
        List<Long> followingIds = followService.followingIds(userId);
        if (followingIds.isEmpty()) {
            return Result.okPage(new ArrayList<>(), 0L);
        }
        // 分页参数，防止越界
        int safePage = Math.max(page, 1);
        int safePageSize = Math.min(Math.max(pageSize, 1), 30);
        String feedKey = FORUM_FOLLOW_FEED_KEY + userId;
        if (!stringRedisTemplate.hasKey(feedKey)) {
            rebuildFollowFeed(userId, followingIds);
        }

        long start = (long) (safePage - 1) * safePageSize;
        long end = start + safePageSize - 1;
        Set<String> cachedIds = stringRedisTemplate.opsForZSet().reverseRange(feedKey, start, end);
        if (cachedIds == null || cachedIds.isEmpty()) {
            return Result.okPage(new ArrayList<>(), safeNumber(stringRedisTemplate.opsForZSet().zCard(feedKey)));
        }

        Set<Long> followingSet = new LinkedHashSet<>(followingIds);
        List<Long> postIds = new ArrayList<>();
        for (String cachedId : cachedIds) {
            postIds.add(Long.valueOf(cachedId));
        }

        List<CampusPost> posts = postMapper.selectBatchIds(postIds);
        Map<Long, CampusPost> postMap = new HashMap<>();
        for (CampusPost post : posts) {
            postMap.put(post.getId(), post);
        }

        List<CampusPost> orderedPosts = new ArrayList<>();
        for (Long postId : postIds) {
            CampusPost post = postMap.get(postId);
            if (post == null || !Integer.valueOf(1).equals(post.getStatus())) {
                continue;
            }
            if (!followingSet.contains(post.getUserId())) {
                continue;
            }
            fillPostView(post);
            orderedPosts.add(post);
        }
        return Result.okPage(orderedPosts, safeNumber(stringRedisTemplate.opsForZSet().zCard(feedKey)));
    }

    /**
     * 查询每日热榜，Redis ZSet 缺失时从 MySQL 按点赞和评论重建。
     */
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    public Result hot(int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 20);
        String hotKey = todayHotKey();
        Set<String> cachedIds = stringRedisTemplate.opsForZSet().reverseRange(hotKey, 0, safeLimit - 1);
        if (cachedIds == null || cachedIds.isEmpty()) {
            List<CampusPost> fallback = postMapper.selectList(new LambdaQueryWrapper<CampusPost>()
                    .eq(CampusPost::getStatus, 1)
                    .ge(CampusPost::getCreateTime, LocalDate.now().atStartOfDay())
                    .orderByDesc(CampusPost::getLikeCount)
                    .orderByDesc(CampusPost::getCommentCount)
                    .orderByDesc(CampusPost::getCreateTime)
                    .last("limit " + safeLimit));
            for (CampusPost post : fallback) {
                addHotScore(hotKey, post.getId(), postHotScore(post));
            }
            cachedIds = stringRedisTemplate.opsForZSet().reverseRange(hotKey, 0, safeLimit - 1);
        }
        if (cachedIds == null || cachedIds.isEmpty()) {
            return Result.ok(new ArrayList<>());
        }

        List<Long> postIds = new ArrayList<>();
        for (String id : cachedIds) {
            postIds.add(Long.valueOf(id));
        }
        List<CampusPost> posts = postMapper.selectBatchIds(postIds);
        Map<Long, CampusPost> postMap = new HashMap<>();
        for (CampusPost post : posts) {
            postMap.put(post.getId(), post);
        }

        List<CampusPost> result = new ArrayList<>();
        for (Long postId : postIds) {
            CampusPost post = postMap.get(postId);
            if (post == null || !Integer.valueOf(1).equals(post.getStatus())) {
                continue;
            }
            fillPostView(post);
            result.add(post);
        }
        return Result.ok(result);
    }

    /**
     * 查询当前用户发布的帖子。
     */
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    public Result myPosts(int page, int pageSize) {
        Page<CampusPost> result = postMapper.selectPage(
                new Page<>(Math.max(page, 1), Math.min(Math.max(pageSize, 1), 30)),
                new LambdaQueryWrapper<CampusPost>()
                        .eq(CampusPost::getUserId, currentUserId())
                        .eq(CampusPost::getStatus, 1)
                        .orderByDesc(CampusPost::getCreateTime)
        );
        result.getRecords().forEach(this::fillPostView);
        return Result.okPage(result.getRecords(), result.getTotal());
    }

    /**
     * 查询帖子详情和评论。
     */
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    public Result detail(Long postId) {
        CampusPost post = postMapper.selectById(postId);
        if (post == null || !Integer.valueOf(1).equals(post.getStatus())) {
            return Result.fail("帖子不存在");
        }
        fillPostView(post);    // 填充帖子视图
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("post", post);
        data.put("comments", queryComments(postId));
        return Result.ok(data);
    }

    /**
     * 发布帖子，写入 MySQL 后推送到粉丝关注动态。
     */
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result createPost(CampusPostCreateDTO request, String idempotencyKey) {
        Long userId = currentUserId();
        // 幂等键缓存的键
        String cacheKey = null;

        String key = idempotencyKey.trim();
        // 只有前端主动传入幂等键时才启用，旧请求仍然可以正常发帖。
        if (StringUtils.hasText(idempotencyKey)) {
            // 幂等键去空格并验证格式

            if (!key.matches("[A-Za-z0-9_-]{1,128}")) {
                return Result.fail("幂等键格式错误");
            }

            cacheKey = POST_FORUM_IDEMPOTENCY_KEY + userId + ":" + key;
            String cachedCampusId = stringRedisTemplate.opsForValue().get(cacheKey);
            if (cachedCampusId != null) {
                CampusPost cachedPost = postMapper.selectById(Long.valueOf(cachedCampusId));
                if (cachedPost != null && Integer.valueOf(1).equals(cachedPost.getStatus())) {
                    fillPostView(cachedPost);
                    return Result.ok(cachedPost);
                }
                // 帖子已不存在时删除旧结果，允许这个幂等键重新执行。
                stringRedisTemplate.delete(cacheKey);
            }

            // 处理标记防止两个相同请求几乎同时进入业务创建。
            Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(
                    cacheKey + ":lock", userId.toString(), 1L, TimeUnit.MINUTES);
            if (!Boolean.TRUE.equals(locked)) {
                return Result.fail("请求正在处理中，请勿重复提交");
            }
        }
        try {
            if (request == null
                    || !StringUtils.hasText(request.getTitle())
                    || !StringUtils.hasText(request.getContent())) {
                return Result.fail("标题和内容不能为空");
            }
            Integer category = request.getCategory() == null ? 6 : request.getCategory();
            if (!CATEGORIES.containsKey(category)) {
                return Result.fail("不支持的内容分类");
            }

            LocalDateTime now = LocalDateTime.now();
            CampusPost post = new CampusPost()
                    .setId(redisIdWorker.nextId("forum:post"))
                    .setUserId(userId)
                    .setCategory(category)
                    .setTitle(request.getTitle().trim())
                    .setContent(request.getContent().trim())
                    .setImages(cleanImages(request.getImages()))
                    .setLikeCount(0)
                    .setCommentCount(0)
                    .setStatus(1)
                    .setIdempotencyKey(key)
                    .setCreateTime(now)
                    .setUpdateTime(now);

            try {
                // 插入帖子
                postMapper.insert(post);
            } catch (DuplicateKeyException e) {
                // 帖子已存在，返回缓存的帖子
                CampusPost existing = postMapper.selectByUserIdAndIdempotencyKey(
                        userId,
                        idempotencyKey
                );
                if (existing != null) {
                    return Result.ok(existing);
                }
                throw e;
            }

//            String key = FORUM_FOLLOW_FEED_KEY + post.getUserId();
            // 获取帖子发布时间
            long publishTime = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            // 推送帖子给粉丝
            pushPostToFollowers(post.getUserId(), post.getId(), publishTime);
            // 增加热榜分数
            addHotScore(todayHotKey(), post.getId(), postHotScore(post));
            // 填充帖子视图
            fillPostView(post);

            if (cacheKey != null) {
                // 只缓存帖子 ID，重复请求会重新查询同一篇帖子，避免缓存整段 JSON。
                stringRedisTemplate.opsForValue().set(
                        cacheKey, post.getId().toString(), POST_IDEMPOTENCY_TTL, TimeUnit.MINUTES);
            }
            return Result.ok(post);
        } finally {
            if (cacheKey != null) {
                stringRedisTemplate.delete(cacheKey + ":lock");
            }
        }
    }

    /**
     * 点赞或取消点赞。
     * <p>
     * Redis ZSet 的 member 是用户 ID，分数是点赞时间；
     * MySQL 的点赞数用于页面展示和热榜回源。
     */
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result toggleLike(Long postId) {
        CampusPost post = postMapper.selectById(postId);
        if (post == null || !Integer.valueOf(1).equals(post.getStatus())) {
            return Result.fail("帖子不存在");
        }

        Long userId = currentUserId();
        String likedKey = FORUM_LIKED_KEY + postId;
        Double oldScore = stringRedisTemplate.opsForZSet().score(likedKey, userId.toString());
        boolean liked;
        if (oldScore == null) {
            stringRedisTemplate.opsForZSet().add(likedKey, userId.toString(), System.currentTimeMillis());
            postMapper.update(null, new LambdaUpdateWrapper<CampusPost>()
                    .eq(CampusPost::getId, postId)
                    .setSql("like_count = like_count + 1"));
            addHotScore(todayHotKey(), postId, 3D);
            liked = true;
        } else {
            stringRedisTemplate.opsForZSet().remove(likedKey, userId.toString());
            postMapper.update(null, new LambdaUpdateWrapper<CampusPost>()
                    .eq(CampusPost::getId, postId)
                    .setSql("like_count = greatest(like_count - 1, 0)"));
            addHotScore(todayHotKey(), postId, -3D);
            liked = false;
        }

        CampusPost latest = postMapper.selectById(postId);
        fillPostView(latest);
        latest.setLiked(liked);
        return Result.ok(latest);
    }

    /**
     * 查询帖子评论。
     */
    @Override
    public Result comments(Long postId) {
        return Result.ok(queryComments(postId));
    }

    /**
     * 新增评论并增加热榜分数。
     */
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result addComment(Long postId, CampusCommentCreateDTO request) {
        if (request == null || !StringUtils.hasText(request.getContent())) {
            return Result.fail("评论内容不能为空");
        }
        CampusPost post = postMapper.selectById(postId);
        if (post == null || !Integer.valueOf(1).equals(post.getStatus())) {
            return Result.fail("帖子不存在");
        }

        CampusComment comment = new CampusComment()
                .setId(redisIdWorker.nextId("forum:comment"))
                .setPostId(postId)
                .setUserId(currentUserId())
                .setContent(request.getContent().trim())
                .setStatus(1)
                .setCreateTime(LocalDateTime.now());
        commentMapper.insert(comment);
        postMapper.update(null, new LambdaUpdateWrapper<CampusPost>()
                .eq(CampusPost::getId, postId)
                .setSql("comment_count = comment_count + 1"));
        addHotScore(todayHotKey(), postId, 2D);
        fillCommentView(comment);
        return Result.ok(comment);
    }

    /**
     * 从已关注用户的最近帖子重建关注动态 ZSet。
     */
    private void rebuildFollowFeed(Long userId, List<Long> followingIds) {
        List<CampusPost> posts = postMapper.selectList(new LambdaQueryWrapper<CampusPost>()
                .in(CampusPost::getUserId, followingIds)// 关注的用户ID
                .eq(CampusPost::getStatus, 1)// 帖子状态
                .orderByDesc(CampusPost::getCreateTime)// 创建时间降序
                .last("limit 200"));// 限制结果集大小为200
        String feedKey = FORUM_FOLLOW_FEED_KEY + userId;
        for (CampusPost post : posts) {
            // 计算分数，使用帖子的创建时间作为分数
            long score = post.getCreateTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            stringRedisTemplate.opsForZSet().add(feedKey, post.getId().toString(), score);
        }
    }

    /**
     * 发布帖子后，把帖子 ID 推送到每个粉丝的收件箱。
     */
    private void pushPostToFollowers(Long authorId, Long postId, long publishTime) {
        List<Follow> followers = followMapper.selectList(new LambdaQueryWrapper<Follow>()
                .eq(Follow::getFollowUserId, authorId));
        for (Follow follow : followers) {
            String feedKey = FORUM_FOLLOW_FEED_KEY + follow.getUserId();
            stringRedisTemplate.opsForZSet().add(feedKey, postId.toString(), publishTime);
            trimFollowFeed(feedKey);
        }
    }

    /**
     * 每个粉丝只保留最近 200 条关注动态。
     */
    private void trimFollowFeed(String feedKey) {
        Long size = stringRedisTemplate.opsForZSet().zCard(feedKey);
        if (size != null && size > 200) {
            stringRedisTemplate.opsForZSet().removeRange(feedKey, 0, size - 201);
        }
    }

    /**
     * 查询有效评论并按时间升序排列。
     */
    private List<CampusComment> queryComments(Long postId) {
        List<CampusComment> comments = commentMapper.selectList(new LambdaQueryWrapper<CampusComment>()
                .eq(CampusComment::getPostId, postId)
                .eq(CampusComment::getStatus, 1)
                .orderByAsc(CampusComment::getCreateTime));
        comments.forEach(this::fillCommentView);
        return comments;
    }

    /**
     * 填充帖子作者和当前用户点赞状态。
     */
    private void fillPostView(CampusPost post) {
        UserDTO user = userFeignClient.getUser(post.getUserId()).getData();
        if (user == null || !StringUtils.hasText(user.getNickName())) {
            post.setUserName("校园用户");
            post.setUserIcon(user == null ? null : user.getIcon());
        } else {
            post.setUserName(user.getNickName());
            post.setUserIcon(user.getIcon());
        }
        //在redis里面查询当前用户是否点赞
        Double score = stringRedisTemplate.opsForZSet().score(
                FORUM_LIKED_KEY + post.getId(),
                currentUserId().toString()
        );
        post.setLiked(score != null);
    }

    /**
     * 填充评论作者信息。
     */
    private void fillCommentView(CampusComment comment) {
        UserDTO user = userFeignClient.getUser(comment.getUserId()).getData();
        comment.setUserName(user == null || !StringUtils.hasText(user.getNickName())
                ? "校园用户"
                : user.getNickName());
        comment.setUserIcon(user == null ? null : user.getIcon());
    }

    /**
     * 图片去空白、去重，最多保留 9 张。
     */
    private String cleanImages(String images) {
        if (!StringUtils.hasText(images)) {
            return null;
        }
        Set<String> uniqueImages = new LinkedHashSet<>();
        String[] parts = images.split(",");
        for (String part : parts) {
            String image = part.trim();
            if (StringUtils.hasText(image)) {
                uniqueImages.add(image);
            }
            if (uniqueImages.size() == 9) {
                break;
            }
        }
        return String.join(",", uniqueImages);
    }

    /**
     * 当前登录用户 ID。
     */
    private Long currentUserId() {
        if (UserHolder.getUser() == null) {
            throw new IllegalStateException("请先登录");
        }
        return UserHolder.getUser().getId();
    }

    /**
     * 当天热榜 Key。
     */
    private String todayHotKey() {
        return FORUM_HOT_KEY + LocalDate.now();
    }

    /**
     * 热榜加减分并设置两天过期时间。
     */
    private void addHotScore(String hotKey, Long postId, double score) {
        stringRedisTemplate.opsForZSet().incrementScore(hotKey, postId.toString(), score);
        stringRedisTemplate.expire(hotKey, FORUM_HOT_TTL, TimeUnit.DAYS);
    }

    /**
     * 点赞数权重 3，评论数权重 2。
     */
    private double postHotScore(CampusPost post) {
        int liked = post.getLikeCount() == null ? 0 : post.getLikeCount();
        int comments = post.getCommentCount() == null ? 0 : post.getCommentCount();
        return liked * 3D + comments * 2D;
    }

    private long safeNumber(Long value) {
        return value == null ? 0L : value;
    }
}
