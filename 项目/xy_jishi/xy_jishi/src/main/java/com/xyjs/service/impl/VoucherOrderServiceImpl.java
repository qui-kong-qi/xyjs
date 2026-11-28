package com.xyjs.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.xyjs.dto.Result;
import com.xyjs.entity.VoucherOrder;
import com.xyjs.mapper.VoucherOrderMapper;
import com.xyjs.service.ISeckillVoucherService;
import com.xyjs.service.IVoucherOrderService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xyjs.utils.RedisIdWorker;
import com.xyjs.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.AopContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import javax.annotation.Resource;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 秒杀订单服务：Lua 原子预校验并写入 Stream + 后台单线程消费落库。
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {
    @Resource
    private ISeckillVoucherService seckillVoucherService;
    @Resource
    private RedisIdWorker redisIdWorker;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private RedissonClient redissonClient;
    // 秒杀 Lua 脚本：静态初始化一次，全局复用，避免重复解析
    private static final DefaultRedisScript<Long> SECKILL_SCRIPT;
    static {
        // 泛型 Long 对应脚本返回类型
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        // 从 resources 根目录加载脚本
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        // 返回码 0/1/2，统一按 Long 判断
        SECKILL_SCRIPT.setResultType(Long.class);
    }
    // 单线程池：仅一个后台线程按序消费 Stream 订单
    private static final ExecutorService SECKILL_EXECUTOR = Executors.newSingleThreadExecutor();
    // 停机标志：容器关闭时置 false，消费线程据此退出循环
    private volatile boolean running = true;
    // Stream 队列名称
    private static final String queueName = "stream.orders:";
    // Bean 初始化即启动消费者，后台线程常驻监听队列
    @PostConstruct
    public void init() {
        SECKILL_EXECUTOR.submit(new VoucherOrderHandler());
    }
    // 容器关闭前：置停机标志并中断阻塞中的线程，避免连接工厂销毁后线程仍访问 Redis
    @PreDestroy
    public void destroy() {
        running = false;
        SECKILL_EXECUTOR.shutdownNow();
    }
    // 消费者任务：循环读取 Stream 订单并落库
    private class VoucherOrderHandler implements Runnable {
        @Override
        public void run() {
            // 死循环：服务运行期间持续消费，容器关闭后退出
            while (running){
                try {
                    // XREADGROUP 读取一条订单消息
                    List<MapRecord<String, Object, Object>> read = stringRedisTemplate.opsForStream().read(
                            // 消费者组 g1 / 消费者 c1
                            Consumer.from("g1", "c1"),
                            // 每次读 1 条，无数据最多阻塞 2 秒
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
                            // 从上次消费位置继续
                            StreamOffset.create(queueName, ReadOffset.lastConsumed())
                    );
                    if(read==null || read.isEmpty()){
                        continue; // 无新消息，回到循环阻塞等待
                    }
                    // 消息 Map 还原为订单对象
                    MapRecord<String, Object, Object> record = read.get(0);
                    Map<Object, Object> value = record.getValue();
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(value, new VoucherOrder(), true);
                    // 加锁并落库
                    handleVoucherOrder(voucherOrder);
                    // ACK 确认，移出 Pending List
                    stringRedisTemplate.opsForStream().acknowledge(queueName, "g1", record.getId());
                } catch (Exception e) {
                    if (!running) {
                        // 停机中断引发的异常，直接退出，不再补偿
                        break;
                    }
                    // 异常不退出线程，转入 Pending List 补偿
                    log.error("处理的订单异常", e);
                    handlePendingList();
                }
            }
        }

        private void handlePendingList() {
            // 死循环：补偿消费未 ACK 的消息，容器关闭后退出
            while (running){
                try {
                    // 从 Pending List 读取一条未确认的消息
                    List<MapRecord<String, Object, Object>> read = stringRedisTemplate.opsForStream().read(
                            // 消费者组 g1 / 消费者 c1
                            Consumer.from("g1", "c1"),
                            // 每次读 1 条，不阻塞
                            StreamReadOptions.empty().count(1),
                            // offset=0：从头读取本消费者的 PEL
                            StreamOffset.create(queueName, ReadOffset.from("0"))
                    );
                    if(read==null || read.isEmpty()){
                        // Pending List 已清空，结束补偿
                        break;
                    }
                    // 消息 Map 还原为订单对象
                    MapRecord<String, Object, Object> record = read.get(0);
                    Map<Object, Object> value = record.getValue();
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(value, new VoucherOrder(), true);
                    // 加锁并落库
                    handleVoucherOrder(voucherOrder);
                    // ACK 确认，移出 Pending List
                    stringRedisTemplate.opsForStream().acknowledge(queueName, "g1", record.getId());
                } catch (Exception e) {
                    if (!running) {
                        // 停机中断引发的异常，直接退出
                        break;
                    }
                    // 异常则睡 2 秒重试，避免空转
                    log.error("处理的Pending List异常", e);
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ex) {
                        // 恢复中断标志，外层循环据 running 判断是否退出
                        Thread.currentThread().interrupt();
                    }

                }
            }
        }

        private void handleVoucherOrder(VoucherOrder voucherOrder) {
            Long userId = voucherOrder.getUserId();
            // 按用户加锁：同一用户串行，防止并发重复下单
            RLock lock = redissonClient.getLock("order:" + userId);
            boolean b = lock.tryLock();
            if (!b) {
                log.error("请勿重复下单");
                return; // 抢锁失败直接返回，否则锁形同虚设
            }
            // 经 proxy 调用使 @Transactional 生效
            try {
                proxy.createVoucherOrder(voucherOrder);
            } finally {
                lock.unlock(); // 事务提交后再释放锁
            }
        }
    }
    // 代理对象：保存供后台消费线程调用（子线程取不到 AopContext）
    private IVoucherOrderService proxy;
    @Override
    public Result seckillVoucher(Long voucherId) {
        Long userId = UserHolder.getUser().getId();
        // ① 生成订单 id，Lua 与后续落库共用，保证一致
        long orderId = redisIdWorker.nextId("order");
        // ② 执行 Lua：原子完成 判库存 + 判一人一单 + 预扣库存 + 记录用户 + 写入 Stream
        Long execute = stringRedisTemplate.execute(SECKILL_SCRIPT, Collections.emptyList(), voucherId.toString(),userId.toString(),String.valueOf(orderId));
        // ③ 解析返回码：0=成功，1=库存不足，2=重复下单
        int result = execute.intValue();
        if(result != 0){
            return result == 1 ? Result.fail("库存不足") : Result.fail("重复下单");
        }
        // ④ 取当前代理对象存入字段，供后台消费线程落库时调用
        proxy = (IVoucherOrderService) AopContext.currentProxy();
        // ⑤ 校验已通过（订单已入 Stream），立即返回订单 id
        return Result.ok(orderId);
    }

    // 实际落库：由后台线程经 proxy 调用，事务生效
    @Transactional
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        // 1. 一人一单：数据库二次校验，兜底防重
        Long userId = voucherOrder.getUserId();
        if(query().eq("user_id", userId).eq("voucher_id", voucherOrder.getVoucherId()).count() > 0){
            log.error("用户已经下单");
            return; // 已下单直接结束
        }
        // 2. 扣库存：乐观锁 stock>0 才扣，防超卖
        boolean success = seckillVoucherService.update()
                .setSql("stock = stock - 1")
                .eq("voucher_id", voucherOrder.getVoucherId()).gt("stock", 0)
                .update();
        if(!success){
            log.error("库存不足");
            return; // 扣减失败结束，不能生成订单
        }
        // 3. 保存订单
        save(voucherOrder);
    }

}
//java判断用户是否已经下单
    /*@Override
    public Result seckillVoucher(Long voucherId) {
        //1.查询优惠券
        SeckillVoucher seckillVoucher = seckillVoucherService.getById(voucherId);
        //判断优惠券是否过期
        if (seckillVoucher.getBeginTime().isAfter(LocalDateTime.now())) {
            return Result.fail("秒杀尚未开始");
        }
        if (seckillVoucher.getEndTime().isBefore(LocalDateTime.now())) {
            return Result.fail("秒杀已结束");
        }
        //判断库存
        if (seckillVoucher.getStock() < 1) {
            return Result.fail("已抢光");
        }

        // 获取当前登录用户id，作为锁的标识（按用户加锁，不同用户互不阻塞，属于细粒度锁）
        Long id = UserHolder.getUser().getId();
        // 注意：id.toString() 每次都会在堆上 new 一个新的 String 对象，多线程下锁的是不同对象，锁会失效；
        // 必须调用 .intern() 把字符串放入 JVM 字符串常量池，相同内容的 userId 在所有线程中返回同一个引用，
        // 才能保证同一用户的并发请求互斥执行
//        SimpleRedisLock simpleRedisLock = new SimpleRedisLock(stringRedisTemplate, "order:" + id);
        // Redisson 获取锁对象，用于替代 SimpleRedisLock。
        RLock lock = redissonClient.getLock("order:" + id);
        boolean b = lock.tryLock();
        if (!b) {
            return Result.fail("请勿重复下单");
        }
        try {
            // 为什么用 AopContext.currentProxy() 而不是直接调用？
            // 1. @Transactional 基于 Spring AOP 代理实现，只有"经过代理对象"的方法调用才会开启事务；
            //    若写成 this.createVoucherOrder(voucherId)（或私有方法直接调用），属于目标对象内部调用，不经过代理，事务注解失效
            // 2. currentProxy() 从 ThreadLocal 中取出当前正在执行的代理对象；
            //    前提是启动类已标注 @EnableAspectJAutoProxy(exposeProxy = true)，把代理暴露到线程上下文，否则抛 IllegalStateException
            // 3. createVoucherOrder 已在 IVoucherOrderService 接口中声明，强转为接口类型后才能调用（JDK 动态代理只能调用接口方法）
            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
            return proxy.createVoucherOrder(voucherId);
        } finally {
            lock.unlock();
        }
    }*/
