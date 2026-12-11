package com.xyjs.service;

import com.xyjs.entity.ShopType;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author Xyjs
 */
public interface IShopTypeService extends IService<ShopType> {

    List<ShopType> queryList();
}
