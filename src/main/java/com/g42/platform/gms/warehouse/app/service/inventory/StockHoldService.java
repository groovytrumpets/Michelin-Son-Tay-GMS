package com.g42.platform.gms.warehouse.app.service.inventory;

import com.g42.platform.gms.common.util.Qty;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.ActionResult;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.HoldRow;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.ItemHolds;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.StaleReason;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.WarehouseHolds;
import com.g42.platform.gms.warehouse.app.service.allocation.StockAllocationService;
import com.g42.platform.gms.warehouse.domain.exception.WarehouseErrorCode;
import com.g42.platform.gms.warehouse.domain.exception.WarehouseException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tra "ai đang giữ hàng" và sửa hai kiểu lệch của số đang giữ.
 *
 * <p>Số "còn" ở báo giá = inventory.quantity − inventory.reserved_quantity. reserved_quantity là số đếm cộng/trừ
 * mỗi lần giữ / nhả (stock_allocation RESERVED), nên có thể lệch theo hai cách:
 * <ol>
 *   <li><b>Lượt giữ bị bỏ quên</b> — phiếu đã huỷ, lịch hẹn đã huỷ, bản báo giá cũ... mà allocation vẫn RESERVED.
 *       Nhả bằng {@link #releaseStale}, chỉ nhận đúng các lượt {@link StaleReason#isReleasable()}.</li>
 *   <li><b>Số đếm lệch</b> — reserved_quantity khác tổng các lượt giữ thật. Sửa bằng {@link #reconcile}.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockHoldService {

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final StockAllocationService allocationService;

    private static final String HOLDS_SQL = """
            SELECT a.allocation_id, a.warehouse_id, a.quantity, a.created_at,
                   a.service_ticket_id, a.estimate_id,
                   t.service_ticket_id AS ticket_exists, t.ticket_code, t.ticket_status,
                   COALESCE(NULLIF(TRIM(t.walk_in_name), ''), ct.full_name) AS ticket_customer,
                   b.booking_id, b.booking_code, b.status AS booking_status, b.scheduled_date,
                   cb.full_name AS booking_customer,
                   e.version AS estimate_version
            FROM stock_allocation a
            LEFT JOIN service_ticket t ON t.service_ticket_id = a.service_ticket_id
            LEFT JOIN customer_profile ct ON ct.customer_id = t.customer_id
            LEFT JOIN booking b ON a.service_ticket_id IS NULL AND b.estimate_id = a.estimate_id
            LEFT JOIN customer_profile cb ON cb.customer_id = b.customer_id
            LEFT JOIN estimate e ON e.estimate_id = a.estimate_id
            WHERE a.item_id = ? AND a.status = 'RESERVED'
            ORDER BY a.created_at, a.allocation_id
            """;

    private static final String INVENTORY_SQL = """
            SELECT i.warehouse_id, w.warehouse_name, i.quantity, i.reserved_quantity
            FROM inventory i
            JOIN warehouse w ON w.warehouse_id = i.warehouse_id
            WHERE i.item_id = ?
            ORDER BY w.warehouse_name
            """;

    /** Mọi kho có tồn / đang giữ / có lượt giữ của mặt hàng; warehouseId != null thì chỉ kho đó. */
    @Transactional(readOnly = true)
    public ItemHolds holds(Integer itemId, Integer warehouseId) {
        List<RawHold> raw = loadRawHolds(itemId);
        Map<Integer, LatestEstimate> latestByTicket = loadLatestEstimates(raw);

        Map<Integer, List<HoldRow>> holdsByWarehouse = new LinkedHashMap<>();
        for (RawHold h : raw) {
            holdsByWarehouse.computeIfAbsent(h.warehouseId, k -> new ArrayList<>())
                    .add(toRow(h, latestByTicket.get(h.serviceTicketId)));
        }

        Map<Integer, Object[]> inventoryByWarehouse = new LinkedHashMap<>();
        jdbcTemplate.query(INVENTORY_SQL, rs -> {
            inventoryByWarehouse.put(rs.getInt("warehouse_id"), new Object[]{
                    rs.getString("warehouse_name"),
                    Qty.nz(rs.getBigDecimal("quantity")),
                    Qty.nz(rs.getBigDecimal("reserved_quantity"))});
        }, itemId);

        // Lượt giữ ở kho không còn dòng tồn — vẫn phải hiện ra, không thì không ai thấy để nhả.
        Set<Integer> orphanWarehouseIds = new LinkedHashSet<>(holdsByWarehouse.keySet());
        orphanWarehouseIds.removeAll(inventoryByWarehouse.keySet());
        Map<Integer, String> orphanNames = loadWarehouseNames(orphanWarehouseIds);

        List<WarehouseHolds> result = new ArrayList<>();
        Set<Integer> warehouseIds = new LinkedHashSet<>(inventoryByWarehouse.keySet());
        warehouseIds.addAll(orphanWarehouseIds);
        for (Integer whId : warehouseIds) {
            if (warehouseId != null && !warehouseId.equals(whId)) {
                continue;
            }
            List<HoldRow> holds = holdsByWarehouse.getOrDefault(whId, List.of());
            Object[] inv = inventoryByWarehouse.get(whId);
            String name = inv != null ? (String) inv[0] : orphanNames.getOrDefault(whId, "Kho #" + whId);
            BigDecimal quantity = inv != null ? (BigDecimal) inv[1] : BigDecimal.ZERO;
            BigDecimal reserved = inv != null ? (BigDecimal) inv[2] : BigDecimal.ZERO;
            if (inv != null && holds.isEmpty() && !Qty.isPositive(quantity) && !Qty.isPositive(reserved)) {
                continue; // kho chưa từng có hàng — không cần hiện
            }
            BigDecimal held = holds.stream().map(HoldRow::quantity).reduce(BigDecimal.ZERO, Qty::add);
            result.add(new WarehouseHolds(whId, name, quantity, reserved, Qty.sub(quantity, reserved), held,
                    !Qty.eq(reserved, held), holds));
        }
        return new ItemHolds(itemId, result);
    }

    /** Đặt lại reserved_quantity = tổng các lượt giữ RESERVED thật của kho đó. */
    @Transactional
    public ActionResult reconcile(Integer itemId, Integer warehouseId, Integer staffId) {
        List<BigDecimal> locked = jdbcTemplate.query(
                "SELECT reserved_quantity FROM inventory WHERE item_id = ? AND warehouse_id = ? FOR UPDATE",
                (rs, i) -> Qty.nz(rs.getBigDecimal(1)), itemId, warehouseId);
        if (locked.isEmpty()) {
            throw new WarehouseException("Mặt hàng chưa có dòng tồn ở kho này.", WarehouseErrorCode.INVALID_QUANTITY);
        }
        BigDecimal before = locked.get(0);
        BigDecimal actual = Qty.nz(jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM stock_allocation "
                        + "WHERE item_id = ? AND warehouse_id = ? AND status = 'RESERVED'",
                BigDecimal.class, itemId, warehouseId));
        int affected = 0;
        if (!Qty.eq(before, actual)) {
            affected = jdbcTemplate.update(
                    "UPDATE inventory SET reserved_quantity = ? WHERE item_id = ? AND warehouse_id = ?",
                    actual, itemId, warehouseId);
            log.warn("Cân lại số đang giữ: item={} kho={} {} → {} (NV {})",
                    itemId, warehouseId, Qty.text(before), Qty.text(actual), staffId);
        }
        return new ActionResult(affected, holds(itemId, null));
    }

    /** Nhả các lượt giữ bị bỏ quên. Lượt nào không thuộc diện được nhả thì từ chối cả yêu cầu. */
    @Transactional
    public ActionResult releaseStale(Integer itemId, List<Integer> allocationIds, Integer staffId) {
        Set<Integer> releasable = new LinkedHashSet<>();
        for (WarehouseHolds wh : holds(itemId, null).warehouses()) {
            for (HoldRow row : wh.holds()) {
                if (row.releasable()) {
                    releasable.add(row.allocationId());
                }
            }
        }
        List<Integer> requested = allocationIds.stream().distinct().toList();
        List<Integer> refused = requested.stream().filter(id -> !releasable.contains(id)).toList();
        if (!refused.isEmpty()) {
            throw new WarehouseException(
                    "Chỉ nhả được hàng đang giữ cho phiếu đã huỷ, lịch hẹn đã huỷ / khách không đến, hoặc bản báo giá cũ. "
                            + "Lượt giữ khác hãy xử lý trên chính phiếu đó.",
                    WarehouseErrorCode.INVALID_QUANTITY);
        }
        int released = allocationService.releaseAllocations(requested, staffId);
        log.info("Nhả {} lượt giữ hàng bị bỏ quên của item={} (NV {})", released, itemId, staffId);
        return new ActionResult(released, holds(itemId, null));
    }

    // ---------------------------------------------------------------- nội bộ

    private List<RawHold> loadRawHolds(Integer itemId) {
        Map<Integer, RawHold> byId = new LinkedHashMap<>();
        jdbcTemplate.query(HOLDS_SQL, rs -> {
            int id = rs.getInt("allocation_id");
            // một báo giá gắn nhiều lịch hẹn (hiếm) → lấy dòng đầu
            byId.putIfAbsent(id, RawHold.from(rs));
        }, itemId);
        return new ArrayList<>(byId.values());
    }

    /** Bản báo giá mới nhất (version cao nhất, hoà thì id lớn nhất) của từng phiếu có lượt giữ. */
    private Map<Integer, LatestEstimate> loadLatestEstimates(List<RawHold> raw) {
        Set<Integer> ticketIds = new LinkedHashSet<>();
        for (RawHold h : raw) {
            if (h.serviceTicketId != null && h.ticketExists) {
                ticketIds.add(h.serviceTicketId);
            }
        }
        Map<Integer, LatestEstimate> latest = new HashMap<>();
        if (ticketIds.isEmpty()) {
            return latest;
        }
        namedJdbc.query(
                "SELECT service_ticket_id, estimate_id, version FROM estimate WHERE service_ticket_id IN (:ids)",
                new MapSqlParameterSource("ids", ticketIds),
                rs -> {
                    int ticketId = rs.getInt("service_ticket_id");
                    LatestEstimate candidate = new LatestEstimate(rs.getInt("estimate_id"), rs.getInt("version"));
                    latest.merge(ticketId, candidate, (a, b) -> a.isNewerThan(b) ? a : b);
                });
        return latest;
    }

    private Map<Integer, String> loadWarehouseNames(Set<Integer> ids) {
        Map<Integer, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        namedJdbc.query("SELECT warehouse_id, warehouse_name FROM warehouse WHERE warehouse_id IN (:ids)",
                new MapSqlParameterSource("ids", ids),
                rs -> {
                    names.put(rs.getInt(1), rs.getString(2));
                });
        return names;
    }

    private static HoldRow toRow(RawHold h, LatestEstimate latest) {
        StaleReason reason = staleReason(h, latest);
        return new HoldRow(
                h.allocationId, h.quantity, h.createdAt,
                h.serviceTicketId, h.ticketCode, h.ticketStatus,
                h.bookingId, h.bookingCode, h.bookingStatus, h.scheduledDate,
                h.estimateId, h.estimateVersion, latest != null ? latest.version : null,
                h.serviceTicketId != null ? h.ticketCustomer : h.bookingCustomer,
                reason, reason != null && reason.isReleasable());
    }

    static StaleReason staleReason(RawHold h, LatestEstimate latest) {
        if (h.serviceTicketId != null) {
            if (!h.ticketExists) {
                return StaleReason.TICKET_MISSING;
            }
            if ("CANCELLED".equals(h.ticketStatus)) {
                return StaleReason.TICKET_CANCELLED;
            }
            if (latest != null && h.estimateId != null && latest.estimateId != h.estimateId
                    && h.estimateVersion != null && latest.version > h.estimateVersion) {
                return StaleReason.OLD_ESTIMATE;
            }
            if ("PAID".equals(h.ticketStatus)) {
                return StaleReason.TICKET_PAID;
            }
            return null;
        }
        if (h.bookingId == null) {
            return StaleReason.NO_OWNER;
        }
        if ("CANCELLED".equals(h.bookingStatus) || "NOT_ARRIVED".equals(h.bookingStatus)) {
            return StaleReason.BOOKING_CLOSED;
        }
        return null;
    }

    record LatestEstimate(int estimateId, int version) {
        boolean isNewerThan(LatestEstimate other) {
            return version != other.version ? version > other.version : estimateId > other.estimateId;
        }
    }

    /** Một dòng của HOLDS_SQL. Package-private để test được {@link #staleReason}. */
    static final class RawHold {
        Integer allocationId;
        Integer warehouseId;
        BigDecimal quantity;
        LocalDateTime createdAt;
        Integer serviceTicketId;
        Integer estimateId;
        boolean ticketExists;
        String ticketCode;
        String ticketStatus;
        String ticketCustomer;
        Integer bookingId;
        String bookingCode;
        String bookingStatus;
        LocalDate scheduledDate;
        String bookingCustomer;
        Integer estimateVersion;

        static RawHold from(ResultSet rs) throws SQLException {
            RawHold h = new RawHold();
            h.allocationId = rs.getInt("allocation_id");
            h.warehouseId = rs.getInt("warehouse_id");
            h.quantity = Qty.nz(rs.getBigDecimal("quantity"));
            Timestamp created = rs.getTimestamp("created_at");
            h.createdAt = created == null ? null : created.toLocalDateTime();
            h.serviceTicketId = (Integer) rs.getObject("service_ticket_id", Integer.class);
            h.estimateId = (Integer) rs.getObject("estimate_id", Integer.class);
            h.ticketExists = rs.getObject("ticket_exists") != null;
            h.ticketCode = rs.getString("ticket_code");
            h.ticketStatus = rs.getString("ticket_status");
            h.ticketCustomer = rs.getString("ticket_customer");
            h.bookingId = (Integer) rs.getObject("booking_id", Integer.class);
            h.bookingCode = rs.getString("booking_code");
            h.bookingStatus = rs.getString("booking_status");
            Date scheduled = rs.getDate("scheduled_date");
            h.scheduledDate = scheduled == null ? null : scheduled.toLocalDate();
            h.bookingCustomer = rs.getString("booking_customer");
            h.estimateVersion = (Integer) rs.getObject("estimate_version", Integer.class);
            return h;
        }
    }
}
