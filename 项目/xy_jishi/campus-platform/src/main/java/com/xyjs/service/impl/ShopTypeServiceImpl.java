package com.xyjs.service.impl;

import cn.hutool.json.JSONUtil;
import com.xyjs.entity.ShopType;
import com.xyjs.mapper.ShopTypeMapper;
import com.xyjs.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.xyjs.utils.RedisConstants.CACHE_SHOP_TTL;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public List<ShopType> queryList() {
        //查询Redis
        String s = stringRedisTemplate.opsForValue().get("shopType:list");
        //判断是否存在
        if (s != null) {
            //存在直接返回
            return JSONUtil.toList(s, ShopType.class);
        }
        //不存在查询数据库
        List<ShopType> shopTypes = list();
        if (shopTypes == null) {
            return null;
        }
        //将数据库查询结果写入Redis
        stringRedisTemplate.opsForValue().set("shopType:list", JSONUtil.toJsonStr(shopTypes), CACHE_SHOP_TTL, TimeUnit.DAYS);
        return shopTypes;
    }
}
