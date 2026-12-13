package com.g42.platform.gms.warehouse.api.dto.hold;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * "Ai đang giữ hàng" của một mặt hàng: tồn thực, số đang giữ và từng lượt giữ (stock_allocation RESERVED).
 *
 * <p>Báo giá hiện "còn" = tồn − đang giữ, còn /warehouse-management hiện tồn thực, nên khi hai số lệch
 * nhau nhân viên cần biết phiếu nào đang giữ — và nhận ra lượt giữ bị bỏ quên (phiếu đã huỷ, bản báo giá
 * cũ...) hoặc số đếm reserved_quantity bị lệch so với các lượt giữ thật.
 */
public final class StockHoldDtos {

    private StockHoldDtos() {
    }

    /** Lý do một lượt giữ bị coi là bỏ quên. {@code releasable} = được phép nhả tay. */
    public enum StaleReason {
        /** Phiếu đã huỷ mà hàng vẫn giữ. */
        TICKET_CANCELLED(true),
        /** Lượt giữ trỏ tới phiếu không còn tồn tại. */
        TICKET_MISSING(true),
        /** Lịch hẹn đã huỷ / khách không đến (job đêm cũng sẽ nhả). */
        BOOKING_CLOSED(true),
        /** Giữ theo bản báo giá cũ của phiếu, phiếu đã có bản mới hơn. */
        OLD_ESTIMATE(true),
        /**
         * Chưa gắn phiếu và không lịch hẹn nào trỏ tới báo giá — không ai dùng tới lượt giữ này nữa
         * (thường do lịch mất liên kết báo giá). Job đêm chỉ nhả sau vài ngày nên cho nhả tay sớm.
         */
        NO_OWNER(true),
        /** Phiếu đã thanh toán mà hàng vẫn ở trạng thái giữ — cần kiểm tra phiếu xuất, KHÔNG cho nhả tay. */
        TICKET_PAID(false);

        private final boolean releasable;

        StaleReason(boolean releasable) {
            this.releasable = releasable;
        }

        public boolean isReleasable() {
            return releasable;
        }
    }

    public record HoldRow(
            Integer allocationId,
            BigDecimal quantity,
            LocalDateTime createdAt,
            Integer serviceTicketId,
            String ticketCode,
            String ticketStatus,
            Integer bookingId,
            String bookingCode,
            String bookingStatus,
            LocalDate scheduledDate,
            Integer estimateId,
            Integer estimateVersion,
            Integer latestEstimateVersion,
            String customerName,
            StaleReason staleReason,
            boolean releasable) {
    }

    /**
     * @param quantity         tồn thực trong kho
     * @param reservedQuantity số "đang giữ" hệ thống đang dùng để tính "còn" (inventory.reserved_quantity)
     * @param heldByTickets    tổng các lượt giữ còn hiệu lực tìm thấy
     * @param mismatch         reservedQuantity ≠ heldByTickets → số đếm bị lệch, cần "Cân lại"
     */
    public record WarehouseHolds(
            Integer warehouseId,
            String warehouseName,
            BigDecimal quantity,
            BigDecimal reservedQuantity,
            BigDecimal available,
            BigDecimal heldByTickets,
            boolean mismatch,
            List<HoldRow> holds) {
    }

    public record ItemHolds(Integer itemId, List<WarehouseHolds> warehouses) {
    }

    public record ReconcileRequest(@NotNull Integer itemId, @NotNull Integer warehouseId) {
    }

    public record ReleaseRequest(@NotNull Integer itemId, @NotEmpty List<Integer> allocationIds) {
    }

    /** Kết quả thao tác + dữ liệu đọc lại để màn hình vẽ lại ngay. */
    public record ActionResult(int affected, ItemHolds holds) {
    }
}
