package com.g42.platform.gms.warehouse.api.controller.inventory;

import com.g42.platform.gms.auth.entity.StaffPrincipal;
import com.g42.platform.gms.authz.PermissionCodes;
import com.g42.platform.gms.common.dto.ApiResponse;
import com.g42.platform.gms.common.dto.ApiResponses;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.ActionResult;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.ItemHolds;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.ReconcileRequest;
import com.g42.platform.gms.warehouse.api.dto.hold.StockHoldDtos.ReleaseRequest;
import com.g42.platform.gms.warehouse.app.service.inventory.StockHoldService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * "Ai đang giữ hàng" — giải thích vì sao báo giá báo "còn 0" trong khi kho vẫn còn hàng,
 * và sửa lượt giữ bị bỏ quên / số đang giữ bị lệch.
 */
@RestController
@RequestMapping("/api/warehouse/stock-holds")
@RequiredArgsConstructor
public class StockHoldController {

    private final StockHoldService stockHoldService;

    /** Đọc: người xem kho hoặc người lập báo giá / bán hàng (thấy "còn 0" ở bảng báo giá). */
    @GetMapping
    @PreAuthorize("hasAnyAuthority('" + PermissionCodes.WAREHOUSE_VIEW + "', '"
            + PermissionCodes.SERVICE_TICKET_VIEW + "', '" + PermissionCodes.PARTS_SALE_CREATE + "')")
    public ResponseEntity<ApiResponse<ItemHolds>> holds(
            @RequestParam Integer itemId,
            @RequestParam(required = false) Integer warehouseId) {
        return ResponseEntity.ok(ApiResponses.success(stockHoldService.holds(itemId, warehouseId)));
    }

    /** Đặt lại số đang giữ của một kho bằng tổng các lượt giữ thật. */
    @PostMapping("/reconcile")
    @PreAuthorize("hasAuthority('" + PermissionCodes.WAREHOUSE_EDIT + "')")
    public ResponseEntity<ApiResponse<ActionResult>> reconcile(
            @Valid @RequestBody ReconcileRequest request,
            @AuthenticationPrincipal StaffPrincipal principal) {
        return ResponseEntity.ok(ApiResponses.success(
                stockHoldService.reconcile(request.itemId(), request.warehouseId(), principal.getStaffId())));
    }

    /** Nhả lượt giữ bị bỏ quên (phiếu đã huỷ, lịch đã huỷ, bản báo giá cũ). */
    @PostMapping("/release")
    @PreAuthorize("hasAuthority('" + PermissionCodes.WAREHOUSE_EDIT + "')")
    public ResponseEntity<ApiResponse<ActionResult>> release(
            @Valid @RequestBody ReleaseRequest request,
            @AuthenticationPrincipal StaffPrincipal principal) {
        return ResponseEntity.ok(ApiResponses.success(
                stockHoldService.releaseStale(request.itemId(), request.allocationIds(), principal.getStaffId())));
    }
}
