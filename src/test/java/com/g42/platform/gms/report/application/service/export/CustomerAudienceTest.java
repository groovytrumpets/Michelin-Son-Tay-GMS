package com.g42.platform.gms.report.application.service.export;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerAudienceTest {

    @Test
    void dealerAndGarageTypesAreDealer() {
        assertThat(CustomerAudience.of("DEALER", false)).isEqualTo(CustomerAudience.DEALER);
        assertThat(CustomerAudience.of("garage", false)).isEqualTo(CustomerAudience.DEALER);
    }

    @Test
    void dealerFlagWinsEvenWhenSwitchedToIndividual() {
        // Đại lý tự chuyển sang vai trò cá nhân ở cổng khách → customer_type = INDIVIDUAL nhưng is_dealer vẫn bật
        assertThat(CustomerAudience.of("INDIVIDUAL", true)).isEqualTo(CustomerAudience.DEALER);
    }

    @Test
    void everythingElseIsRetail() {
        assertThat(CustomerAudience.of("INDIVIDUAL", false)).isEqualTo(CustomerAudience.RETAIL);
        assertThat(CustomerAudience.of(null, false)).isEqualTo(CustomerAudience.RETAIL);
        assertThat(CustomerAudience.of("", false)).isEqualTo(CustomerAudience.RETAIL);
        assertThat(CustomerAudience.of("BROKER", false)).isEqualTo(CustomerAudience.RETAIL);
    }

    @Test
    void parseFilterTreatsUnknownAsNoFilter() {
        assertThat(CustomerAudience.parseFilter("DEALER")).isEqualTo(CustomerAudience.DEALER);
        assertThat(CustomerAudience.parseFilter(" retail ")).isEqualTo(CustomerAudience.RETAIL);
        assertThat(CustomerAudience.parseFilter("ALL")).isNull();
        assertThat(CustomerAudience.parseFilter(null)).isNull();
        assertThat(CustomerAudience.parseFilter("")).isNull();
    }
}
