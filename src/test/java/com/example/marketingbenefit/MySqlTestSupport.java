package com.example.marketingbenefit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("test")
public abstract class MySqlTestSupport {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    private final Set<Long> createdIds = new HashSet<>();

    @BeforeEach
    void verifyTestDatabaseBeforeAnyWrites() {
        assertTestDatabase();
    }

    protected long track(long id) {
        createdIds.add(id);
        return id;
    }

    @AfterEach
    void deleteOnlyRowsCreatedByThisTest() {
        assertTestDatabase();
        for (long id : createdIds) {
            jdbcTemplate.update("DELETE FROM coupon_template WHERE id = ?", id);
        }
        createdIds.clear();
    }

    private void assertTestDatabase() {
        assertThat(jdbcTemplate.queryForObject("SELECT DATABASE()", String.class))
                .isEqualTo("marketing_benefit_test");
        assertThat(jdbcTemplate.queryForObject("SELECT CURRENT_USER()", String.class))
                .isEqualTo("marketing_benefit_test@%");
    }
}
