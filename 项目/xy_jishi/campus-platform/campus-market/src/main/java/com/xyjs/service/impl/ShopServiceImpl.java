package com.xyjs.service.impl;



import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;


import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xyjs.dto.Result;
import com.xyjs.entity.Shop;
import com.xyjs.mapper.ShopMapper;
import com.xyjs.service.IShopService;
import com.xyjs.utils.CacheClient;
import com.xyjs.utils.RedisData;
import io.micrometer.common.util.StringUtils;
import jakarta.annotation.Resource;


import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;


import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.xyjs.utils.RedisConstants.*;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private CacheClient cacheClient;


    //根据id查询店铺
    @Override
    public Result queryShopById(Long id) {

        //解决缓存穿透
        //Result getRedis = getResult(id);
        //互斥锁解决缓存击穿
        /*Shop shop = cacheClient.getWithMutexLock(CACHE_SHOP_KEY, id, Shop.class, CACHE_SHOP_TTL, this::getById, TimeUnit.DAYS);
        if (shop == null) {
            return Result.fail("店铺不存在");
        }*/
        //逻辑过期解决缓存击穿
        Shop shop = cacheClient.getWithLogicalExpire(CACHE_SHOP_KEY, id, Shop.class, CACHE_SHOP_TTL, this::getById, TimeUnit.DAYS);
        return Result.ok(shop);
    }

    //创建线程池
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    private Shop getCacheWithLogicalExpire(Long id) {
        String key = CACHE_SHOP_KEY + id;
        //在Redis获取缓存
        String shopJson = stringRedisTemplate.opsForValue().get(key);
        //判断是否存在
        //isNotBlank 判断是否不为空，不为空返回true，为空返回false(null,"",换行符)
        if (StringUtils.isBlank(shopJson)) {
            return null;
        }
        //命中，反序列化为对象，获取逻辑过期时间
        RedisData redisData = JSONUtil.toBean(shopJson, RedisData.class);
        JSONObject data = (JSONObject) redisData.getData();
        Shop shop = JSONUtil.toBean(data, Shop.class);
        LocalDateTime expireTime = redisData.getExpireTime();
        //判断是否过期
        if (expireTime.isAfter(LocalDateTime.now())) {
            //未过期，返回店铺信息
            return shop;
        }
        //过期，尝试获取互斥锁
        String lockKey = CACHE_SHOP_KEY + id + "_lock";
        boolean isLocked = tryLock(lockKey);
        //获取失败，返回过期店铺信息
        if (expireTime.isAfter(LocalDateTime.now())) {
            return shop;
        }
        if (isLocked) {
            //获取成功，开启独立线程，返回过期店铺信息
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    this.saveShop2Redis(id, 20L);

                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {//释放锁
                    deleteLock(lockKey);
                }
            });
        }
        //获取失败，返回过期店铺信息
        return shop;
    }

    //重建缓存
    public void saveShop2Redis(Long id, Long expireTime) {
        Shop shop = getById(id); // 从数据库获取店铺信息
        RedisData redisData = new RedisData();
        redisData.setData(shop);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(expireTime));
        stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, JSONUtil.toJsonStr(redisData));
    }

    private Shop getqueryWithMutex(Long id) {
        String key = CACHE_SHOP_KEY + id;
        String lockKey = CACHE_SHOP_KEY + id + "_lock";
        //在Redis获取缓存
        String shopJson = stringRedisTemplate.opsForValue().get(key);
        //判断是否存在
        //isNotBlank 判断是否不为空，不为空返回true，为空返回false(null,"",换行符)
        if (StringUtils.isNotBlank(shopJson)) {
            //存在直接返回
            Shop shop = JSONUtil.toBean(shopJson, Shop.class);
            return shop;
        }
        if (shopJson != null) {
            return null;
        }
        Shop shop = null;
        try {
            //获取锁
            boolean isLocked = tryLock(lockKey);
            if (!isLocked) {
                //获取锁失败，等待重试
                Thread.sleep(50);
                return getqueryWithMutex(id);
            }
            //获取锁成功
            if (stringRedisTemplate.opsForValue().get(key) == null) {
                //不存在去数据库查询
                shop = getById(id);
                if (shop == null) {
                    //存入空值，防止缓存穿透
                    stringRedisTemplate.opsForValue().set(key, " ", CACHE_NULL_TTL, TimeUnit.DAYS);
                    //返回错误信息
                    return null;
                }
                //存入Redis
                stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(shop), CACHE_SHOP_TTL, TimeUnit.DAYS);
            }
            //返回数据库
            return shop;
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        } finally {
            deleteLock(lockKey);
        }

    }


    private Result getResult(Long id) {
        String key = CACHE_SHOP_KEY + id;
        String lockKey = CACHE_SHOP_KEY + id + "_lock";
        //在Redis获取缓存
        String shopJson = stringRedisTemplate.opsForValue().get(key);
        //判断是否存在
        //isNotBlank 判断是否不为空，不为空返回true，为空返回false(null,"",换行符)
        if (StringUtils.isNotBlank(shopJson)) {
            //存在直接返回
            Shop shop = JSONUtil.toBean(shopJson, Shop.class);
            return Result.ok(shop);
        }
        if (shopJson != null) {
            return Result.fail("店铺不存在");
        }
        //不存在去数据库查询
        Shop shop = getById(id);
        if (shop == null) {
            //存入空值，防止缓存穿透
            stringRedisTemplate.opsForValue().set(key, " ", CACHE_NULL_TTL, TimeUnit.DAYS);
            //返回错误信息
            return Result.fail("店铺不存在");
        }
        //存入Redis
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(shop), CACHE_SHOP_TTL, TimeUnit.DAYS);

        //返回数据库
        return Result.ok(shop);
    }

    //获取锁
    private boolean tryLock(String s) {
        return Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(s, "1", 10, TimeUnit.MINUTES));
    }

    // 释放锁
    private void deleteLock(String s) {
        stringRedisTemplate.delete(s);
    }

    @Override
    public Result updateShop(Shop shop) {
        if (shop.getId() == null) {
            return Result.fail("店铺id不能为空");
        }
        //更新数据库
        updateById(shop);
        //删除缓存
        stringRedisTemplate.delete(CACHE_SHOP_KEY + shop.getId());
        return Result.ok();
    }
}
