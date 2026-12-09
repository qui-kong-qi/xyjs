package com.xyjs.controller;


import com.xyjs.dto.Result;
import com.xyjs.service.IVoucherOrderService;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/voucher-order")
public class VoucherOrderController {
    @Resource
    private IVoucherOrderService voucherOrderService;
    // 秒杀优惠券下单
    @PostMapping("seckill/{id}")
    public Result seckillVoucher(@PathVariable("id") Long voucherId,
                                 @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {

        return voucherOrderService.seckillVoucher(voucherId, idempotencyKey);
    }
}
