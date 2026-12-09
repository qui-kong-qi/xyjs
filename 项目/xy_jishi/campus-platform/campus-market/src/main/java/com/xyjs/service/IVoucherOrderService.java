package com.xyjs.service;

import com.xyjs.dto.Result;
import com.xyjs.entity.VoucherOrder;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
public interface IVoucherOrderService extends IService<VoucherOrder> {
    // 优惠券秒杀
    Result seckillVoucher(Long voucherId, String idempotencyKey);
    // 创建优惠券订单
    void createVoucherOrder(VoucherOrder voucherOrder);
}
