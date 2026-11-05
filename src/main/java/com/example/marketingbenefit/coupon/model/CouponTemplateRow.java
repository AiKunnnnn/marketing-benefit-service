package com.example.marketingbenefit.coupon.model;

// Mutable only at the database mapping boundary, including generated-key writeback.
public class CouponTemplateRow {

    private Long id;
    private String name;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
