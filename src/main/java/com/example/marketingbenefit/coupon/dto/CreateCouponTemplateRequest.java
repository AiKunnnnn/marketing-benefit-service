package com.example.marketingbenefit.coupon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateCouponTemplateRequest(
        @NotBlank @Size(max = 100)
        // Align blank validation with String.strip(), including Unicode whitespace.
        @Pattern(regexp = "(?s).*\\P{javaWhitespace}.*", message = "must contain a non-whitespace character") String name) {
}
