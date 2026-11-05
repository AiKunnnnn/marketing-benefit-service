package com.example.marketingbenefit.coupon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.marketingbenefit.MySqlTestSupport;
import com.example.marketingbenefit.coupon.model.CouponTemplate;
import com.example.marketingbenefit.coupon.service.CouponTemplateService;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class CouponTemplateServiceTests extends MySqlTestSupport {

    @Autowired
    private CouponTemplateService service;

    @Test
    void directCreatePersistsNormalizedNameAndReturnsDatabaseId() {
        CouponTemplate created = service.create("\u2003直接调用优惠券\u2003");
        track(created.id());
        assertThat(created.id()).isPositive();
        assertThat(created.name()).isEqualTo("直接调用优惠券");
        assertThat(service.findById(created.id())).contains(created);
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM coupon_template WHERE id = ?",
                String.class, created.id())).isEqualTo(created.name());
    }

    @ParameterizedTest
    @MethodSource("invalidNames")
    void directCallsCannotBypassNameInvariants(String name) {
        Long before = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM coupon_template", Long.class);
        assertThatThrownBy(() -> service.create(name)).isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM coupon_template", Long.class))
                .isEqualTo(before);
    }

    static Stream<String> invalidNames() {
        return Stream.of(null, "", "   ", "\t\r\n", "\u2003", "\u0000", "券".repeat(101),
                " " + "券".repeat(99) + " ");
    }

    @Test
    void directCallsPreserveFrozenNonBreakingSpaceBoundary() {
        CouponTemplate created = service.create("\u00a0");
        track(created.id());
        assertThat(service.findById(created.id())).contains(new CouponTemplate(created.id(), "\u00a0"));
    }
}
