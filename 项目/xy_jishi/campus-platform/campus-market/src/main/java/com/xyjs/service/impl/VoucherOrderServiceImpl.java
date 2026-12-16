package com.xyjs.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.VoucherOrder;
import com.xyjs.mapper.VoucherMapper;
import com.xyjs.mapper.VoucherOrderMapper;
import com.xyjs.service.ISeckillVoucherService;
import com.xyjs.service.IVoucherOrderService;
import com.xyjs.utils.RedisIdWorker;
import com.xyjs.utils.UserHolder;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;


import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.xyjs.utils.RedisConstants.POST_VOUCHER_IDEMPOTENCY_KEY;

/**
 * 秒杀订单服务：Lua 原子预校验并写入 Stream + 后台单线程消费落库。
 *
 * @author Xyjs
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
    // 自身代理：后台消费线程必须经代理调用 createVoucherOrder，@Transactional 才会生效。
    // @Lazy 用于打断自引用，字段注入在 @PostConstruct 之前完成，消费线程启动时一定可用，
    //注入一个延迟代理，真正需要用到该 Bean 时才去容器里取，从而打破启动阶段的循环依赖。
    @Lazy
    @Autowired
    private IVoucherOrderService proxy;
    // 秒杀 Lua 脚本：静态初始化一次，全局复用，避免重复解析
    private static final DefaultRedisScript<String> SECKILL_SCRIPT;

    static {
        // String 返回：'0'=成功，'1'=库存不足，'2'=重复下单，'IDEMPOTENT:<orderId>'=同幂等键重试
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        // 从 resources 根目录加载脚本
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        SECKILL_SCRIPT.setResultType(String.class);
    }

    // 单线程池：仅一个后台线程按序消费 Stream 订单
    // 不能用 static：Bean 销毁时会 shutdown，静态池被关闭后第二个容器（集成测试/热重启）再提交会抛 RejectedExecutionException
    private ExecutorService seckillExecutor;
    // 停机标志：容器关闭时置 false，消费线程据此退出循环
    private volatile boolean running = true;
    // Stream 队列名称
    private static final String queueName = "stream.orders:";
    // 消费者组 / 消费者名
    private static final String CONSUMER_GROUP = "g1";
    private static final String CONSUMER_NAME = "c1";
    @Autowired
    private VoucherMapper voucherMapper;
    @Autowired
    private VoucherOrderMapper voucherOrderMapper;

    // Bean 初始化即启动消费者，后台线程常驻监听队列
    @PostConstruct
    public void init() {
        // 先确保消费者组存在，否则 XREADGROUP 会报 NOGROUP，订单永远消费不到
        ensureConsumerGroup();// 吞掉异常
        // 在线程池里创建消费者线程
        seckillExecutor = Executors.newSingleThreadExecutor();
        //submit 提交
        seckillExecutor.submit(new VoucherOrderHandler());
    }

    // 创建消费者组；MKSTREAM 保证队列不存在时一并创建
    private void ensureConsumerGroup() {
        try {
            stringRedisTemplate.opsForStream().createGroup(queueName, ReadOffset.from("0"), CONSUMER_GROUP);
        } catch (Exception e) {
            // 组已存在（BUSYGROUP）属正常情况，忽略即可
            log.debug("消费者组已存在或创建失败：{}", e.getMessage());
        }
    }

    // 判断异常链中是否包含 NOGROUP（队列或消费者组被删除）
    private static boolean isNoGroupError(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains("NOGROUP")) {
                return true;
            }
        }
        return false;
    }

    // 判断是否为连接工厂已停机（STOPPING/STOPPED）引发的异常：属停机竞态，直接退出线程
    private static boolean isConnectionFactoryStopped(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof IllegalStateException && t.getMessage() != null
                    && t.getMessage().contains("LettuceConnectionFactory is STOP")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 停机钩子：必须监听 ContextClosedEvent，而不是只依赖 @PreDestroy。
     * <p>
     * 容器关闭顺序是：publishEvent(ContextClosedEvent) -> lifecycleProcessor.onClose() -> destroyBeans()。
     * LettuceConnectionFactory 是 SmartLifecycle（默认 phase=0），在 onClose() 阶段就已经被 stop()、
     * 连接工厂进入 STOPPING 状态；而 @PreDestroy 要到 destroyBeans() 才执行。
     * 若只靠 @PreDestroy 置停止标志，中间这段窗口里消费线程仍会去读 Redis，于是抛出
     * IllegalStateException: LettuceConnectionFactory is STOPPING。
     * <p>
     * 在 ContextClosedEvent 阶段停线程并等待其真正退出，就能保证连接工厂停止后不再有 Redis 访问。
     */
    //shutdown关闭
    @EventListener(ContextClosedEvent.class)
    public void shutdown() {
        // 先置标志，让循环体在下次判断时退出
        running = false;
        if (seckillExecutor == null) {
            return;
        }
        // 打断阻塞中的 XREADGROUP（Lettuce 同步命令阻塞在 Future.get() 上，可被中断）
        seckillExecutor.shutdownNow();//shutdownNow关闭线程
        try {
            // 等待消费线程真正结束，避免它在连接工厂停止后继续发起命令
            // awaitTermination 等待线程结束
            if (!seckillExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                log.warn("秒杀订单消费线程未能在 5 秒内退出");
            }
            // 捕获异常之后，正常来说会终止程序，但这里是为了示例代码的完整性
        } catch (InterruptedException e) {
            // 恢复中断状态
            Thread.currentThread().interrupt();
        }
    }

    //destroy销毁
    // 兜底：非容器关闭路径（如直接调用 destroy）时同样停线程
    @PreDestroy
    public void destroy() {
        shutdown();
    }

    // 消费者任务：循环读取 Stream 订单并落库
    private class VoucherOrderHandler implements Runnable {
        @Override
        public void run() {
            // 死循环：服务运行期间持续消费，容器关闭后退出
            while (running) {
                try {
                    // XREADGROUP 读取一条订单消息
                    List<MapRecord<String, Object, Object>> read = stringRedisTemplate.opsForStream().read(
                            // 消费者组 g1 / 消费者 c1
                            Consumer.from(CONSUMER_GROUP, CONSUMER_NAME),
                            // 每次读 1 条，无数据最多阻塞 2 秒
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
                            // 从上次消费位置继续
                            StreamOffset.create(queueName, ReadOffset.lastConsumed())
                    );
                    if (read == null || read.isEmpty()) {
                        continue; // 无新消息，回到循环阻塞等待
                    }
                    // 消息 Map 还原为订单对象
                    //Record  记录
                    //获取读到的第一条消息，即最新的一条消息，(流名称，消息字段名，消息字段值)
                    MapRecord<String, Object, Object> record = read.get(0);
                    Map<Object, Object> value = record.getValue();
                    //把消息 Map 还原为订单对象
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(value, new VoucherOrder(), true);
                    // 加锁并落库
                    handleVoucherOrder(voucherOrder);
                    // ACK 确认，移出 Pending List
                    //acknowledge 确认
                    stringRedisTemplate.opsForStream().acknowledge(queueName, CONSUMER_GROUP, record.getId());
                } catch (Exception e) {
                    if (!running || isConnectionFactoryStopped(e)) {
                        // 停机中断或连接工厂已停止引发的异常，直接退出，不再补偿
                        break;
                    }
                    if (isNoGroupError(e)) {
                        // 队列或消费者组被删除（如 Redis 重启），重建后继续读取
                        ensureConsumerGroup();
                        continue;
                    }
                    // 异常不退出线程，转入 Pending List 补偿
                    log.error("处理的订单异常", e);
                    handlePendingList();
                }
            }
        }

        private void handlePendingList() {
            // 死循环：补偿消费未 ACK 的消息，容器关闭后退出
            while (running) {
                try {
                    // 从 Pending List 读取一条未确认的消息
                    List<MapRecord<String, Object, Object>> read = stringRedisTemplate.opsForStream().read(
                            // 消费者组 g1 / 消费者 c1
                            Consumer.from(CONSUMER_GROUP, CONSUMER_NAME),
                            // 每次读 1 条，不阻塞
                            StreamReadOptions.empty().count(1),
                            // offset=0：从头读取本消费者的 PEL
                            StreamOffset.create(queueName, ReadOffset.from("0"))
                    );
                    if (read == null || read.isEmpty()) {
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
                    stringRedisTemplate.opsForStream().acknowledge(queueName, CONSUMER_GROUP, record.getId());
                } catch (Exception e) {
                    if (!running || isConnectionFactoryStopped(e)) {
                        // 停机中断或连接工厂已停止引发的异常，直接退出
                        break;
                    }
                    if (isNoGroupError(e)) {
                        // 消费者组丢失时重建，避免空转
                        ensureConsumerGroup();
                        continue;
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
                // 不能直接 return：外层随后会 ACK，订单消息会被永久丢弃。
                // 抛异常让外层跳过 ACK，消息留在 Pending List 中重试。
                throw new IllegalStateException("获取下单锁失败，稍后重试，userId=" + userId);                }
            // 经 proxy 调用使 @Transactional 生效（幂等键已由 seckill.lua 原子写入，不再在落库分支后盲写）
            try {
                proxy.createVoucherOrder(voucherOrder);
            } finally {
                // 锁可能因超时已释放，先判断再解锁，避免 IllegalMonitorStateException
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }
        }
    }

    // 秒杀优惠券
    @Override
    public Result seckillVoucher(Long voucherId, String idempotencyKey) {
        // 登录校验：UserHolder 为空时直接取 getId() 会 NPE，先拦截
        UserDTO userDTO = UserHolder.getUser();
        if (userDTO == null) {
            return Result.fail("请先登录");
        }
        // 验证幂等键格式
        if (StrUtil.isBlank(idempotencyKey) || !idempotencyKey.trim().matches("[A-Za-z0-9_-]{1,128}")) {
            return Result.fail("幂等键格式错误");
        }
        String key = idempotencyKey.trim();
        Long userId = userDTO.getId();
        String cacheKey = POST_VOUCHER_IDEMPOTENCY_KEY + userId + ":" + key;
        String cacheOrderId = stringRedisTemplate.opsForValue().get(cacheKey);
        if (cacheOrderId != null) {
            // 异步入队即已保证订单有效性，直接返回原订单号，不能因尚未落库而删缓存
            return Result.ok(Long.valueOf(cacheOrderId));
        }
        // 生成订单 id，Lua 与后续落库共用，保证一致
        long orderId = redisIdWorker.nextId("order");
        // 执行 Lua：原子完成 幂等判重 + 判库存 + 判一人一单 + 预扣库存 + 记录用户 + 写入 Stream + 写入幂等键
        String result = stringRedisTemplate.execute(
                SECKILL_SCRIPT,
                Collections.emptyList(),
                voucherId.toString(),
                userId.toString(),
                String.valueOf(orderId),
                key
        );
        // 脚本返回 null 说明未执行成功，避免直接拆箱导致 NPE
        if (result == null) {
            log.error("秒杀脚本执行失败，voucherId={}", voucherId);
            return Result.fail("秒杀失败，请稍后重试");
        }
        if (result.startsWith("IDEMPOTENT:")) {
            return Result.ok(Long.valueOf(result.substring("IDEMPOTENT:".length())));
        }
        if ("1".equals(result)) {
            return Result.fail("库存不足");
        }
        if ("2".equals(result)) {
            // 若 Redis 幂等缓存过期后同一幂等键重试，按 (user_id, idempotency_key) 回查 DB 返回原订单号
            VoucherOrder existing = voucherOrderMapper.selectOne(new QueryWrapper<VoucherOrder>()
                    .eq("user_id", userId)
                    .eq("idempotency_key", key));
            if (existing != null) {
                stringRedisTemplate.opsForValue().set(cacheKey, String.valueOf(existing.getId()), 15, TimeUnit.MINUTES);
                return Result.ok(existing.getId());
            }
            return Result.fail("重复下单");
        }
        if (!"0".equals(result)) {
            log.error("秒杀脚本返回未知结果，voucherId={}, result={}", voucherId, result);
            return Result.fail("秒杀失败，请稍后重试");
        }
        // 校验已通过（订单已入 Stream），立即返回订单 id
        return Result.ok(orderId);
    }

    // 实际落库：由后台线程经 proxy 调用，事务生效
    @Transactional
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        // 1. 一人一单：数据库二次校验，兜底防重
        Long userId = voucherOrder.getUserId();
        if (query().eq("user_id", userId).eq("voucher_id", voucherOrder.getVoucherId()).count() > 0) {
            log.error("用户已经下单");
            return; // 已下单直接结束
        }
       // 2. 保存订单（唯一键冲突时幂等忽略，避免卡死 Pending List）
        try {
                save(voucherOrder);
        } catch (DuplicateKeyException e) {
            VoucherOrder exist = voucherOrderMapper.selectOne(new QueryWrapper<VoucherOrder>()
                                .eq("user_id", userId)
                                .eq("voucher_id", voucherOrder.getVoucherId()));

            if (exist == null) {
                // 不是同一笔订单的冲突（比如幂等键撞了）→ 不能吞：抛异常回滚 + 不 ACK 重试
                throw e;
            }
            log.warn("重复订单，幂等忽略，orderId={}", exist.getId());
            return; // 还没扣库存，外层 ACK 是干净的
        }
        // 3. 扣库存：乐观锁 stock>0 才扣，防超卖
        boolean success = seckillVoucherService.update()
                .setSql("stock = stock - 1")
                .eq("voucher_id", voucherOrder.getVoucherId())
                .gt("stock", 0)
                .update();
        if (!success) {
            throw new IllegalStateException("扣减库存失败，voucherId=" + voucherOrder.getVoucherId());
        }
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
