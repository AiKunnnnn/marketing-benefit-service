package com.example.marketingbenefit.coupon.service;

import com.example.marketingbenefit.coupon.mapper.CouponTemplateMapper;
import com.example.marketingbenefit.coupon.model.CouponTemplate;
import com.example.marketingbenefit.coupon.model.CouponTemplateRow;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class CouponTemplateService {

    private final CouponTemplateMapper mapper;

    public CouponTemplateService(CouponTemplateMapper mapper) {
        this.mapper = mapper;
    }

    public CouponTemplate create(String name) {
        // Preserve the raw-length and T03 whitespace rules for non-HTTP callers too.
        if (name == null || name.length() > 100 || name.trim().isEmpty() || name.isBlank()) {
            throw new IllegalArgumentException("name must be non-blank and at most 100 UTF-16 code units");
        }
        CouponTemplateRow row = new CouponTemplateRow();
        row.setName(name.strip());
        mapper.insert(row);
        return toModel(row);
    }

    public Optional<CouponTemplate> findById(long id) {
        return Optional.ofNullable(mapper.findById(id)).map(CouponTemplateService::toModel);
    }

    private static CouponTemplate toModel(CouponTemplateRow row) {
        return new CouponTemplate(row.getId(), row.getName());
    }
}
