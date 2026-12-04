package com.example.marketingbenefit.coupon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.marketingbenefit.MySqlTestSupport;
import com.example.marketingbenefit.coupon.mapper.CouponTemplateMapper;
import com.example.marketingbenefit.coupon.model.CouponTemplateRow;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessException;

@SpringBootTest
class CouponTemplateMapperTests extends MySqlTestSupport {

    @Autowired
    private CouponTemplateMapper mapper;

    @Autowired
    private DataSource dataSource;

    @Test
    void mysql84TableMatchesFrozenSchema() {
        assertThat(jdbcTemplate.queryForObject("SELECT VERSION()", String.class)).startsWith("8.4.");
        List<Map<String, Object>> columns = jdbcTemplate.queryForList("""
                SELECT COLUMN_NAME, DATA_TYPE, IS_NULLABLE, COLUMN_KEY, EXTRA,
                       CHARACTER_MAXIMUM_LENGTH, CHARACTER_SET_NAME
                FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'coupon_template'
                ORDER BY ORDINAL_POSITION
                """);
        assertThat(columns).hasSize(10);
        assertThat(columns.get(0)).containsEntry("COLUMN_NAME", "id")
                .containsEntry("DATA_TYPE", "bigint").containsEntry("IS_NULLABLE", "NO")
                .containsEntry("COLUMN_KEY", "PRI").containsEntry("EXTRA", "auto_increment");
        assertThat(columns.get(1)).containsEntry("COLUMN_NAME", "name")
                .containsEntry("DATA_TYPE", "varchar").containsEntry("IS_NULLABLE", "NO")
                .containsEntry("CHARACTER_SET_NAME", "utf8mb4");
        assertThat(((Number) columns.get(1).get("CHARACTER_MAXIMUM_LENGTH")).intValue()).isEqualTo(100);
    }

    @Test
    void insertWritesBackGeneratedKeyAndSelectMapsTheRealRow() {
        CouponTemplateRow row = new CouponTemplateRow();
        row.setName("SQL参数 '); DROP TABLE coupon_template; -- 😀");
        assertThat(mapper.insert(row)).isEqualTo(1);
        track(row.getId());
        assertThat(row.getId()).isPositive();
        CouponTemplateRow found = mapper.findById(row.getId());
        assertThat(found.getId()).isEqualTo(row.getId());
        assertThat(found.getName()).isEqualTo(row.getName());
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM coupon_template WHERE id = ?",
                String.class, row.getId())).isEqualTo(row.getName());
    }

    @Test
    void absentRowMapsToNull() {
        assertThat(mapper.findById(Long.MAX_VALUE)).isNull();
    }

    @Test
    void databaseConstraintFailureIsTranslatedWithoutFallback() {
        CouponTemplateRow row = new CouponTemplateRow();
        assertThatThrownBy(() -> mapper.insert(row)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(row.getId()).isNull();
    }

    @Test
    void databaseRejectsOverlongName() {
        CouponTemplateRow row = new CouponTemplateRow();
        row.setName("券".repeat(101));
        assertThatThrownBy(() -> mapper.insert(row)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(row.getId()).isNull();
    }

    @Test
    void testAccountCannotReadDevelopmentData() {
        assertThatThrownBy(() -> jdbcTemplate.queryForList(
                "SELECT id FROM marketing_benefit.coupon_template LIMIT 0"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void wrongDatabaseCredentialsFailExplicitly() throws Exception {
        String url;
        try (var connection = dataSource.getConnection()) {
            url = connection.getMetaData().getURL();
        }
        SQLException failure = assertThrows(SQLException.class, () -> {
            try (var ignored = DriverManager.getConnection(url, "marketing_benefit_test",
                    "intentionally-wrong-password")) {
                throw new AssertionError("Invalid credentials unexpectedly connected");
            }
        });
        assertThat(failure.getSQLState()).isEqualTo("28000");
    }
}
