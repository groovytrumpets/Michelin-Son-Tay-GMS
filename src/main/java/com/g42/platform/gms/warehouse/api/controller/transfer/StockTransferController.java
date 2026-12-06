package com.g42.platform.gms.warehouse.api.controller.transfer;

import com.g42.platform.gms.auth.entity.StaffPrincipal;
import com.g42.platform.gms.authz.PermissionCodes;
import com.g42.platform.gms.common.dto.ApiResponse;
import com.g42.platform.gms.common.dto.ApiResponses;
import com.g42.platform.gms.warehouse.api.dto.transfer.CreateStockTransferRequest;
import com.g42.platform.gms.warehouse.api.dto.transfer.StockTransferResponse;
import com.g42.platform.gms.warehouse.api.dto.transfer.TransferableStockDto;
import com.g42.platform.gms.warehouse.app.service.transfer.StockTransferService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Phiếu điều chuyển nội bộ giữa các kho (/stock-transfers).
 * Tạo là hoàn tất luôn — trừ kho chuyển, cộng kho nhận — không có nháp / duyệt / huỷ.
 */
@RestController
@RequestMapping("/api/warehouse/stock-transfers")
@RequiredArgsConstructor
public class StockTransferController {

    private final StockTransferService stockTransferService;

    /** Danh sách phiếu. warehouseId = kho chuyển HOẶC kho nhận. */
    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.STOCK_TRANSFER_VIEW + "')")
    public ResponseEntity<ApiResponse<Page<StockTransferResponse>>> list(
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) Integer fromWarehouseId,
            @RequestParam(required = false) Integer toWarehouseId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponses.success(stockTransferService.search(
                warehouseId, fromWarehouseId, toWarehouseId, fromDate, toDate, search, page, size)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.STOCK_TRANSFER_VIEW + "')")
    public ResponseEntity<ApiResponse<StockTransferResponse>> getById(@PathVariable Integer id) {
        return ResponseEntity.ok(ApiResponses.success(stockTransferService.getById(id)));
    }

    /** Mặt hàng còn hàng khả dụng (tồn − đang giữ) ở kho chuyển, lọc theo tên / SKU. */
    @GetMapping("/transferable")
    @PreAuthorize("hasAuthority('" + PermissionCodes.STOCK_TRANSFER_CREATE + "')")
    public ResponseEntity<ApiResponse<List<TransferableStockDto>>> transferable(
            @RequestParam Integer warehouseId,
            @RequestParam(required = false) String keyword) {
        return ResponseEntity.ok(ApiResponses.success(stockTransferService.transferable(warehouseId, keyword)));
    }

    /** Lập và hoàn tất phiếu điều chuyển trong một lần. */
    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.STOCK_TRANSFER_CREATE + "')")
    public ResponseEntity<ApiResponse<StockTransferResponse>> create(
            @Valid @RequestBody CreateStockTransferRequest request,
            @AuthenticationPrincipal StaffPrincipal principal) {
        return ResponseEntity.ok(ApiResponses.success(
                stockTransferService.create(request, principal.getStaffId())));
    }
}
