package com.g42.platform.gms.customercare.application.service;

import com.g42.platform.gms.customercare.api.dto.CareDtos.CareCustomerRow;
import com.g42.platform.gms.customercare.infrastructure.jdbc.CareDataReader.VisitNoteRow;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lưu ý / yêu cầu trên phiếu tự đưa khách lên đầu danh sách CSKH (sheet tháng 12, dòng 16). */
class CareVisitNotesTest {

    private static final LocalDateTime DEC_12 = LocalDateTime.of(2026, 12, 12, 9, 0);
    private static final LocalDateTime OCT_9 = LocalDateTime.of(2026, 10, 9, 8, 30);

    private static CareCustomerRow callable() {
        CareCustomerRow row = new CareCustomerRow();
        row.setCustomerId(1447);
        row.setPhone("0912345678");
        return row;
    }

    private static VisitNoteRow note(LocalDateTime at, String code, String text) {
        return new VisitNoteRow(1447, at, "SYSTEM", code, text);
    }

    @Test
    void noteNeverCalledAboutPutsCustomerOnTop() {
        CareCustomerRow row = callable();
        CustomerCareService.applyVisitNotes(row,
                List.of(note(DEC_12, "ST-NB-0006", "CHÂN VAN, DẦU SỐ"), note(OCT_9, "MST_CFD3N6", "KIỂM TRA DẦU SỐ")),
                null);
        assertTrue(row.isNotePending());
        assertFalse(row.isManualNotePending());
        assertEquals(DEC_12, row.getNotePendingAt());
        assertEquals(2, row.getPendingVisitNotes().size());
        assertEquals("ST-NB-0006", row.getPendingVisitNotes().get(0).getTicketCode());
    }

    @Test
    void onlyNotesAfterLastReachedCallOrDismissCount() {
        CareCustomerRow row = callable();
        CustomerCareService.applyVisitNotes(row,
                List.of(note(DEC_12, "ST-NB-0006", "CHÂN VAN"), note(OCT_9, "MST_CFD3N6", "KIỂM TRA DẦU SỐ")),
                LocalDateTime.of(2026, 11, 1, 10, 0));
        assertEquals(1, row.getPendingVisitNotes().size());

        CareCustomerRow handled = callable();
        CustomerCareService.applyVisitNotes(handled, List.of(note(DEC_12, "ST-NB-0006", "CHÂN VAN")), DEC_12);
        assertFalse(handled.isNotePending());
        assertTrue(handled.getPendingVisitNotes().isEmpty());
    }

    @Test
    void stoppedOrNoPhoneCustomersAreNotPrioritised() {
        CareCustomerRow stopped = callable();
        stopped.setDoNotContact(true);
        CustomerCareService.applyVisitNotes(stopped, List.of(note(DEC_12, "A", "x")), null);
        assertFalse(stopped.isNotePending());

        CareCustomerRow noPhone = callable();
        noPhone.setPhone(null);
        CustomerCareService.applyVisitNotes(noPhone, List.of(note(DEC_12, "A", "x")), null);
        assertFalse(noPhone.isNotePending());
    }

    @Test
    void keepsAtMostThreeNotesAndLaterManualPendingTime() {
        CareCustomerRow row = callable();
        LocalDateTime manualAt = DEC_12.plusDays(1);
        row.setNotePending(true);
        row.setManualNotePending(true);
        row.setNotePendingAt(manualAt);
        CustomerCareService.applyVisitNotes(row, List.of(
                note(DEC_12, "A", "1"), note(DEC_12.minusDays(1), "B", "2"),
                note(DEC_12.minusDays(2), "C", "3"), note(DEC_12.minusDays(3), "D", "4")), null);
        assertEquals(3, row.getPendingVisitNotes().size());
        assertEquals(manualAt, row.getNotePendingAt());
        assertTrue(row.isManualNotePending());
    }
}
