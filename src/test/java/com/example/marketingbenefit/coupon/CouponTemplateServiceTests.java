package com.example.marketingbenefit.coupon;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.marketingbenefit.coupon.model.CouponTemplate;
import com.example.marketingbenefit.coupon.service.CouponTemplateService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class CouponTemplateServiceTests {

    @Test
    void concurrentCreatesHaveUniqueIdsAndRemainReadable() throws Exception {
        CouponTemplateService service = new CouponTemplateService();
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Callable<CouponTemplate>> tasks = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                String name = "优惠券-" + i;
                tasks.add(() -> service.create(name));
            }
            List<Future<CouponTemplate>> results = executor.invokeAll(tasks, 10, TimeUnit.SECONDS);
            Set<Long> ids = new HashSet<>();
            Set<String> names = new HashSet<>();
            for (Future<CouponTemplate> result : results) {
                CouponTemplate template = result.get();
                assertThat(template.id()).isPositive();
                assertThat(ids.add(template.id())).isTrue();
                names.add(template.name());
                assertThat(service.findById(template.id())).contains(template);
            }
            assertThat(ids).hasSize(100);
            assertThat(names).hasSize(100);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }
}
