package com.example.marketingbenefit.coupon.mapper;

import com.example.marketingbenefit.coupon.model.CouponTemplateRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CouponTemplateMapper {

    int insert(CouponTemplateRow row);

    CouponTemplateRow findById(@Param("id") long id);
}
