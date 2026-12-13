package com.g42.platform.gms.warehouse.app.service.inventory;

import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.StaleReason;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockHoldServiceTest {

    private static StockHoldService.RawHold ticketHold(String status, int estimateId, int version) {
        StockHoldService.RawHold h = new StockHoldService.RawHold();
        h.serviceTicketId = 10;
        h.ticketExists = true;
        h.ticketStatus = status;
        h.estimateId = estimateId;
        h.estimateVersion = version;
        return h;
    }

    @Test
    void activeTicketOnLatestEstimateIsNotStale() {
        var latest = new StockHoldService.LatestEstimate(5, 2);
        assertNull(StockHoldService.staleReason(ticketHold("HOLDING", 5, 2), latest));
        assertNull(StockHoldService.staleReason(ticketHold("ESTIMATED", 5, 2), latest));
    }

    @Test
    void cancelledMissingAndOldVersionAreReleasable() {
        var latest = new StockHoldService.LatestEstimate(7, 3);
        assertEquals(StaleReason.TICKET_CANCELLED, StockHoldService.staleReason(ticketHold("CANCELLED", 7, 3), latest));
        assertEquals(StaleReason.OLD_ESTIMATE, StockHoldService.staleReason(ticketHold("ESTIMATED", 4, 1), latest));

        var missing = ticketHold(null, 4, 1);
        missing.ticketExists = false;
        assertEquals(StaleReason.TICKET_MISSING, StockHoldService.staleReason(missing, null));

        assertTrue(StaleReason.TICKET_CANCELLED.isReleasable());
        assertTrue(StaleReason.OLD_ESTIMATE.isReleasable());
    }

    @Test
    void paidTicketIsFlaggedButNotReleasable() {
        var latest = new StockHoldService.LatestEstimate(5, 2);
        StaleReason reason = StockHoldService.staleReason(ticketHold("PAID", 5, 2), latest);
        assertEquals(StaleReason.TICKET_PAID, reason);
        assertFalse(reason.isReleasable());
    }

    @Test
    void bookingHoldStaleOnlyWhenBookingClosed() {
        StockHoldService.RawHold h = new StockHoldService.RawHold();
        h.bookingId = 611;
        h.bookingStatus = "CONFIRMED";
        assertNull(StockHoldService.staleReason(h, null));
        h.bookingStatus = "NOT_ARRIVED";
        assertEquals(StaleReason.BOOKING_CLOSED, StockHoldService.staleReason(h, null));
        h.bookingStatus = "CANCELLED";
        assertEquals(StaleReason.BOOKING_CLOSED, StockHoldService.staleReason(h, null));
    }

    /** Ca thật 13/12: lịch mất estimate_id nên lượt giữ của báo giá không còn ai trỏ tới. */
    @Test
    void holdWithoutTicketOrBookingIsReleasableOrphan() {
        StockHoldService.RawHold h = new StockHoldService.RawHold();
        h.estimateId = 1062;
        StaleReason reason = StockHoldService.staleReason(h, null);
        assertEquals(StaleReason.NO_OWNER, reason);
        assertTrue(reason.isReleasable());
    }
}
