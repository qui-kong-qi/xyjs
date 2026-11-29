package com.xyjs.controller;


import com.xyjs.dto.Result;
import com.xyjs.entity.ShopType;
import com.xyjs.service.IShopTypeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * <p>
 * 前端控制器
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/shop-type")
public class ShopTypeController {
    @Resource
    private IShopTypeService typeService;

    // 查询店铺分类列表（缓存）
    @GetMapping("list")
    public Result queryTypeList() {
        List<ShopType> typeList = typeService.queryList();
        return Result.ok(typeList);
    }
}
