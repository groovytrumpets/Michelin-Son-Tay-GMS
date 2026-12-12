package com.g42.platform.gms.branch.service;

import com.g42.platform.gms.common.service.DocumentSequenceCounter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketNumberServiceTest {

    @Mock
    private DocumentSequenceCounter counter;
    @Mock
    private BranchDirectory branchDirectory;
    @Mock
    private JdbcTemplate jdbcTemplate;
    @InjectMocks
    private TicketNumberService service;

    @Test
    void codeStartsWithBranchThenTypeThenRunningNumber() {
        when(branchDirectory.resolve(2)).thenReturn(2);
        when(branchDirectory.codeOf(2)).thenReturn("BS");
        when(counter.next("PHIEU:BS-SX")).thenReturn(7L);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), any(), any())).thenReturn(false);

        assertThat(service.next(TicketNumberService.TYPE_SERVICE, 2)).isEqualTo("BS-SX-0007");
    }

    @Test
    void takenCodeIsSkipped() {
        when(branchDirectory.resolve(null)).thenReturn(1);
        when(branchDirectory.codeOf(1)).thenReturn("ST");
        when(counter.next("PHIEU:ST-BH")).thenReturn(3L, 4L);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq("ST-BH-0003"), eq("ST-BH-0003")))
                .thenReturn(true);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq("ST-BH-0004"), eq("ST-BH-0004")))
                .thenReturn(false);

        assertThat(service.next(TicketNumberService.TYPE_PARTS_SALE, null)).isEqualTo("ST-BH-0004");
    }

    @Test
    void branchPrefixIsCleanedAndShortEnoughForTheCodeColumns() {
        assertThat(TicketNumberService.branchPrefix("Sơn Tây")).isEqualTo("SONTAY");
        assertThat(TicketNumberService.branchPrefix("st-2")).isEqualTo("ST2");
        assertThat(TicketNumberService.branchPrefix("MICHELIN_SON_TAY")).hasSize(TicketNumberService.MAX_BRANCH_PREFIX);
        assertThat(TicketNumberService.branchPrefix(null)).isEqualTo("MST");
        assertThat(TicketNumberService.branchPrefix("--")).isEqualTo("MST");
        // booking_code / ticket_code là VARCHAR(20): mã dài nhất + hậu tố phiếu bổ sung vẫn vừa
        String longest = TicketNumberService.branchPrefix("ABCDEFGHIJ") + "-SX-99999" + "-NB12";
        assertThat(longest.length()).isLessThanOrEqualTo(20);
    }
}
