package com.example.marketingbenefit.coupon.controller;

import com.example.marketingbenefit.coupon.dto.CouponTemplateResponse;
import com.example.marketingbenefit.coupon.dto.CreateCouponTemplateRequest;
import com.example.marketingbenefit.coupon.model.CouponTemplate;
import com.example.marketingbenefit.coupon.service.CouponTemplateService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/coupon-templates")
public class CouponTemplateController {

    private final CouponTemplateService service;

    public CouponTemplateController(CouponTemplateService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<CouponTemplateResponse> create(
            @Valid @RequestBody CreateCouponTemplateRequest request) {
        CouponTemplateResponse response = toResponse(service.create(request.name()));
        URI location = URI.create("/api/v1/coupon-templates/" + response.id());
        return ResponseEntity.created(location).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<CouponTemplateResponse> findById(@PathVariable @Positive long id) {
        return service.findById(id)
                .map(template -> ResponseEntity.ok(toResponse(template)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static CouponTemplateResponse toResponse(CouponTemplate template) {
        return new CouponTemplateResponse(template.id(), template.name());
    }
}
