package com.example.marketingbenefit.coupon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.marketingbenefit.MySqlTestSupport;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class CouponTemplateHttpTests extends MySqlTestSupport {

    private static final String API = "/api/v1/coupon-templates";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void createReturnsGeneratedIdAndLocation() throws Exception {
        JsonNode first = createAndRead("新人注册优惠券", "新人注册优惠券");
        JsonNode second = createAndRead("复购优惠券", "复购优惠券");

        assertThat(first.get("id").asLong()).isPositive();
        assertThat(second.get("id").asLong()).isPositive().isNotEqualTo(first.get("id").asLong());
    }

    @Test
    void createdTemplateCanBeRead() throws Exception {
        JsonNode created = createAndRead("新人注册优惠券", "新人注册优惠券");

        mockMvc.perform(get(API + "/" + created.get("id").asLong()))
                .andExpect(status().isOk())
                .andExpect(content().json(created.toString(), JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"name\":null}", "{\"name\":\"\"}",
            "{\"name\":\"   \"}", "{\"name\":\"\\t\\r\\n\"}", "{\"name\":\"\u2003\"}"})
    void missingNullOrBlankNameReturns400(String body) throws Exception {
        mockMvc.perform(post(API).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @MethodSource("overlongNames")
    void originalNameOver100CodeUnitsReturns400(String name) throws Exception {
        mockMvc.perform(post(API).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name))))
                .andExpect(status().isBadRequest());
    }

    static Stream<String> overlongNames() {
        return Stream.of("券".repeat(101), " " + "券".repeat(99) + " ");
    }

    @Test
    void exactly100CodeUnitsIsAccepted() throws Exception {
        createAndRead("券".repeat(100), "券".repeat(100));
        createAndRead(" " + "券".repeat(98) + " ", "券".repeat(98));
    }

    @ParameterizedTest
    @ValueSource(strings = {"  新人注册优惠券  ", "\t新人注册优惠券\r\n", "\u2003新人注册优惠券\u2003"})
    void stripsWhitespaceBeforeSaving(String name) throws Exception {
        JsonNode created = createAndRead(name, "新人注册优惠券");

        mockMvc.perform(get(API + "/" + created.get("id").asLong()))
                .andExpect(status().isOk())
                .andExpect(content().json(created.toString(), JsonCompareMode.STRICT));
    }

    @Test
    void nonBreakingSpaceIsPreserved() throws Exception {
        createAndRead("\u00a0", "\u00a0");
    }

    @Test
    void absentPositiveIdReturns404() throws Exception {
        mockMvc.perform(get(API + "/" + Long.MAX_VALUE))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "1.5", "9223372036854775808"})
    void invalidIdReturns400(String id) throws Exception {
        mockMvc.perform(get(API + "/" + id))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{\"name\":}", "null", ""})
    void malformedOrMissingJsonBodyReturns400(String body) throws Exception {
        mockMvc.perform(post(API).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    private JsonNode createAndRead(String inputName, String savedName) throws Exception {
        MvcResult result = mockMvc.perform(post(API).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", inputName))))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value(savedName))
                .andReturn();
        JsonNode created = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        track(created.get("id").asLong());
        assertThat(created.get("id").asLong()).isPositive();
        assertThat(created.size()).isEqualTo(2);
        assertThat(result.getResponse().getHeader("Location"))
                .isEqualTo(API + "/" + created.get("id").asLong());
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM coupon_template WHERE id = ?",
                String.class, created.get("id").asLong())).isEqualTo(savedName);
        return created;
    }
}
