package com.xyjs.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xyjs.dto.Result;
import com.xyjs.entity.Shop;


/**
 * <p>
 * 服务类
 * </p>
 *
 * @author Xyjs
 */
public interface IShopService extends IService<Shop> {

    Result queryShopById(Long id);

    Result updateShop(Shop shop);
}
