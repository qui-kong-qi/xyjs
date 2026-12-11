package com.xyjs.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.dto.UserProfileVO;
import com.xyjs.entity.Follow;
import com.xyjs.entity.UserInfo;
import com.xyjs.feign.UserFeignClient;
import com.xyjs.mapper.FollowMapper;
import com.xyjs.service.IFollowService;
import com.xyjs.utils.UserHolder;
import org.apache.seata.spring.annotation.GlobalTransactional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.xyjs.utils.RedisConstants.FOLLOWING_KEY;
import static com.xyjs.utils.RedisConstants.TASK_FOLLOW_KEY;

/**
 * 用户关注服务。
 * <p>
 * MySQL 保存关注关系和用户资料，Redis Set 保存关注集合，
 * Redis ZSet 保存粉丝收到的校园帖子动态。
 */
@Service
public class FollowServiceImpl extends ServiceImpl<FollowMapper, Follow> implements IFollowService {

    @Resource
    private FollowMapper followMapper;

    @Resource
    private UserFeignClient userFeignClient;



    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 关注或取消关注，重复操作不会重复写入。
     */
    @GlobalTransactional(rollbackFor = Exception.class)
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result follow(Long targetUserId, Boolean isFollow) {
        Long userId = currentUserId();
        if (userId.equals(targetUserId)) {
            return Result.fail("不能关注自己");
        }
        Result<UserDTO> targetUser = userFeignClient.getUser(targetUserId);
        if (targetUser == null || targetUser.getData() == null) {
            return Result.fail("用户不存在");
        }
        if (isFollow == null) {
            return Result.fail("缺少关注状态");
        }

        Follow oldFollow = followMapper.selectOne(new LambdaQueryWrapper<Follow>()
                .eq(Follow::getUserId, userId)
                .eq(Follow::getFollowUserId, targetUserId)
                .last("limit 1"));
        if (isFollow) {
            if (oldFollow == null) {
                Follow follow = new Follow()
                        .setUserId(userId)
                        .setFollowUserId(targetUserId);
                followMapper.insert(follow);
                changeFollowCounts(userId, targetUserId, 1);
                stringRedisTemplate.opsForSet().add(FOLLOWING_KEY + userId, targetUserId.toString());
            }
        } else {
            if (oldFollow != null) {
                followMapper.deleteById(oldFollow.getId());
                changeFollowCounts(userId, targetUserId, -1);
                stringRedisTemplate.opsForSet().remove(FOLLOWING_KEY + userId, targetUserId.toString());
            }
        }
        stringRedisTemplate.delete(TASK_FOLLOW_KEY + userId);
        return Result.ok(isFollow);
    }

    /**
     * 判断当前用户是否关注目标用户。
     */
    @Override
    public Result isFollow(Long targetUserId) {
        return Result.ok(isFollowing(currentUserId(), targetUserId));
    }

    /**
     * 查询当前用户关注的人，返回公开简介所需的头像、名称和城市。
     */
    @Override
    public Result followingUsers() {
        List<Long> followingIds = followingIds(currentUserId());
        return Result.ok(buildUserSummaries(followingIds));
    }

    /**
     * 查询其他用户的公开资料，同时返回是否互关和共同关注。
     */
    @Override
    public Result publicProfile(Long targetUserId) {
        Long userId = currentUserId();
        UserProfileVO profile = userFeignClient.getProfile(targetUserId).getData();
        if (profile == null) {
            return Result.fail("用户不存在");
        }

        // 公开主页不返回手机号和密码状态。
        profile.setPhone(null);
        profile.setHasPassword(null);

        boolean followed = isFollowing(userId, targetUserId);
        boolean mutualFollow = followed && isFollowing(targetUserId, userId);
        profile.setFollowed(followed);
        profile.setMutualFollow(mutualFollow);
        profile.setCommonFollows(buildUserDtos(commonFollowingIds(userId, targetUserId)));
        return Result.ok(profile);
    }

    /**
     * 查询当前用户与目标用户共同关注的人。
     */
    @Override
    public Result commonFollows(Long targetUserId) {
        Long userId = currentUserId();
        return Result.ok(buildUserDtos(commonFollowingIds(userId, targetUserId)));
    }

    /**
     * 优先从 Redis Set 读取关注用户，缓存不存在时从 MySQL 重建。
     */
    @Override
    public List<Long> followingIds(Long userId) {
        String key = FOLLOWING_KEY + userId;
        Set<String> cachedIds = stringRedisTemplate.opsForSet().members(key);
        if (stringRedisTemplate.hasKey(key) && cachedIds != null) {
            return toLongList(cachedIds);
        }

        List<Follow> follows = followMapper.selectList(new LambdaQueryWrapper<Follow>()
                .eq(Follow::getUserId, userId));
        List<Long> ids = new ArrayList<>();
        for (Follow follow : follows) {
            ids.add(follow.getFollowUserId());
            stringRedisTemplate.opsForSet().add(key, follow.getFollowUserId().toString());
        }
        return ids;
    }

    /**
     * 判断关注关系时以 MySQL 为准，避免 Redis 数据丢失导致误判。
     */
    private boolean isFollowing(Long userId, Long targetUserId) {
        return followMapper.selectCount(new LambdaQueryWrapper<Follow>()
                .eq(Follow::getUserId, userId)
                .eq(Follow::getFollowUserId, targetUserId)) > 0;
    }

    /**
     * 关注关系变化时同步个人页上的关注数和粉丝数。
     */
    private void changeFollowCounts(Long userId, Long targetUserId, int delta) {
        Result<UserInfo> mineResult = userFeignClient.getInfoById(userId);
        requireRemoteServiceSuccess(mineResult);
        UserInfo mine = mineResult.getData();
        if (mine == null) {
            mine = new UserInfo().setUserId(userId).setFollowee(0).setFans(0);
        }
        mine.setFollowee(Math.max(0, safeNumber(mine.getFollowee()) + delta));
        requireRemoteServiceSuccess(userFeignClient.saveOrUpdate(mine));

        Result<UserInfo> targetResult = userFeignClient.getInfoById(targetUserId);
        requireRemoteServiceSuccess(targetResult);
        UserInfo target = targetResult.getData();
        if (target == null) {
            target = new UserInfo().setUserId(targetUserId).setFollowee(0).setFans(0);
        }
        target.setFans(Math.max(0, safeNumber(target.getFans()) + delta));
        requireRemoteServiceSuccess(userFeignClient.saveOrUpdate(target));
    }

    /**
     * Feign 的 fallback 不会自动抛异常，必须检查业务返回值并主动失败，
     * 否则 @GlobalTransactional 会把降级结果误判为成功，无法触发回滚。
     */
    private void requireRemoteServiceSuccess(Result<?> result) {
        if (result == null || !Boolean.TRUE.equals(result.getSuccess())) {
            String message = result == null || result.getErrorMsg() == null
                    ? "用户服务更新失败，请稍后重试"
                    : result.getErrorMsg();
            throw new IllegalStateException(message);
        }
    }

    /**
     * 计算双方共同关注 ID。
     */
    private List<Long> commonFollowingIds(Long userId, Long targetUserId) {
        List<Long> mine = followingIds(userId);
        List<Long> target = followingIds(targetUserId);
        Set<Long> targetSet = new HashSet<>(target);
        List<Long> common = new ArrayList<>();
        for (Long id : mine) {
            if (targetSet.contains(id)) {
                common.add(id);
            }
        }
        return common;
    }

    /**
     * 构造关注动态中的用户卡片。
     */
    private List<UserProfileVO> buildUserSummaries(List<Long> userIds) {
        List<UserProfileVO> users = new ArrayList<>();
        for (Long userId : userIds) {
            UserProfileVO profile = userFeignClient.getProfile(userId).getData();
            if (profile == null) {
                continue;
            }
            profile.setPhone(null);
            profile.setHasPassword(null);
            users.add(profile);
        }
        return users;
    }

    /**
     * 共同关注只返回公开信息。
     */
    private List<UserDTO> buildUserDtos(List<Long> userIds) {
        List<UserDTO> users = new ArrayList<>();
        for (Long userId : userIds) {
            UserDTO user = userFeignClient.getUser(userId).getData();
            if (user == null) {
                continue;
            }
            UserDTO dto = new UserDTO();
            dto.setId(user.getId());
            dto.setNickName(user.getNickName());
            dto.setIcon(user.getIcon());
            users.add(dto);
        }
        return users;
    }

    /**
     * Redis 返回字符串集合，这里统一转成用户 ID。
     */
    private List<Long> toLongList(Set<String> values) {
        List<Long> ids = new ArrayList<>();
        for (String value : values) {
            ids.add(Long.valueOf(value));
        }
        return ids;
    }

    /**
     * 空统计字段按 0 处理。
     */
    private int safeNumber(Integer value) {
        return value == null ? 0 : value;
    }

    /**
     * 获取当前登录用户 ID。
     */
    private Long currentUserId() {
        if (UserHolder.getUser() == null) {
            throw new IllegalStateException("请先登录");
        }
        return UserHolder.getUser().getId();
    }
}
