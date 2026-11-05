package com.example.marketingbenefit.coupon.service;

import com.example.marketingbenefit.coupon.model.CouponTemplate;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;

@Service
public class CouponTemplateService {

    // Temporary T03 storage: replace both fields with MyBatis / MySQL in T04.
    private final ConcurrentHashMap<Long, CouponTemplate> templates = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong();

    public CouponTemplate create(String name) {
        // MVC validates the original request before invoking this method.
        CouponTemplate template = new CouponTemplate(nextId.incrementAndGet(), name.strip());
        templates.put(template.id(), template);
        return template;
    }

    public Optional<CouponTemplate> findById(long id) {
        return Optional.ofNullable(templates.get(id));
    }
}
