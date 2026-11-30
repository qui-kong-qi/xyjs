package java.com.xyjs;

import com.xyjs.service.impl.ShopServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

@SpringBootTest
public class Time {

    @Resource
    public ShopServiceImpl shopService;

    @Test
    public void s() {
        shopService.saveShop2Redis(1L, 20L);
        shopService.saveShop2Redis(2L, 20L);
        shopService.saveShop2Redis(3L, 20L);
        shopService.saveShop2Redis(4L, 20L);
        shopService.saveShop2Redis(5L, 20L);
        shopService.saveShop2Redis(6L, 20L);
        shopService.saveShop2Redis(7L, 20L);
        shopService.saveShop2Redis(8L, 20L);
        shopService.saveShop2Redis(9L, 20L);
        shopService.saveShop2Redis(10L, 20L);
        shopService.saveShop2Redis(11L, 20L);
        shopService.saveShop2Redis(12L, 20L);
        shopService.saveShop2Redis(13L, 20L);
        shopService.saveShop2Redis(14L, 20L);
        shopService.saveShop2Redis(15L, 20L);
        shopService.saveShop2Redis(16L, 20L);
        shopService.saveShop2Redis(17L, 20L);
        shopService.saveShop2Redis(18L, 20L);
        shopService.saveShop2Redis(19L, 20L);
        shopService.saveShop2Redis(20L, 20L);
        shopService.saveShop2Redis(21L, 20L);
        shopService.saveShop2Redis(22L, 20L);
        shopService.saveShop2Redis(23L, 20L);
        shopService.saveShop2Redis(24L, 20L);
        shopService.saveShop2Redis(25L, 20L);
        shopService.saveShop2Redis(26L, 20L);
        shopService.saveShop2Redis(27L, 20L);
        shopService.saveShop2Redis(28L, 20L);
        shopService.saveShop2Redis(29L, 20L);
        shopService.saveShop2Redis(30L, 20L);

    }
}
