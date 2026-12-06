package com.g42.platform.gms.estimation.api.controller;


import com.g42.platform.gms.auth.entity.StaffPrincipal;
import com.g42.platform.gms.common.dto.ApiResponse;
import com.g42.platform.gms.common.dto.ApiResponses;
import com.g42.platform.gms.common.enums.EstimateEnum;
import com.g42.platform.gms.estimation.api.dto.CommissionAllocationDto;
import com.g42.platform.gms.estimation.api.dto.EstimateRespondDto;
import com.g42.platform.gms.estimation.api.dto.EstimateViaAllocationDto;
import com.g42.platform.gms.estimation.api.dto.StockAllocationDto;
import com.g42.platform.gms.estimation.api.dto.ItemCateDto;
import com.g42.platform.gms.estimation.api.dto.request.AssignItemWarehouseReqDto;
import com.g42.platform.gms.estimation.api.dto.request.EstimateItemReqDto;
import com.g42.platform.gms.estimation.api.dto.request.EstimateRequestDto;
import com.g42.platform.gms.estimation.app.service.CommissionAllocationService;
import com.g42.platform.gms.estimation.app.service.EstimateService;
import com.g42.platform.gms.estimation.app.service.StockAllocationService;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@AllArgsConstructor
@RequestMapping("/api/service-ticket/estimate/")
public class EstimateController {
    private final EstimateService estimateService;
    private final StockAllocationService stockAllocationService;
    private final CommissionAllocationService commissionAllocationService;

    @GetMapping("/{serviceTicketId}")
    public ResponseEntity<ApiResponse<List<EstimateRespondDto>>> getEstimateTicketByCode(@PathVariable Integer serviceTicketId){
        List<EstimateRespondDto> estimate = estimateService.getEstimateByCode(serviceTicketId);
        return ResponseEntity.ok(ApiResponses.success(estimate));
    }
    @GetMapping("/{bookingId}/bookingId")
    public ResponseEntity<ApiResponse<EstimateRespondDto>> getEstimateTicketByBooking(@PathVariable Integer bookingId){
        EstimateRespondDto estimate = estimateService.getEstimateByBookingId(bookingId);
        return ResponseEntity.ok(ApiResponses.success(estimate));
    }

    @PostMapping()
    public ResponseEntity<ApiResponse<EstimateRespondDto>> createEstimate(@RequestBody EstimateRequestDto request){
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponses.success(estimateService.createEstimate(request))
        );
    }
    @PutMapping("/{estimateId}")
    public ResponseEntity<ApiResponse<EstimateRespondDto>> updateEstimate(@PathVariable Integer estimateId, @RequestBody EstimateRequestDto request){
        return ResponseEntity.ok(
                ApiResponses.success(estimateService.updateEstimate(estimateId, request))
        );
    }
    @PutMapping("/{estimateItemId}/item")
    public ResponseEntity<ApiResponse<EstimateItemReqDto>> updateEstimateItem(@PathVariable Integer estimateItemId, @RequestBody EstimateItemReqDto request){
        return ResponseEntity.ok(
                ApiResponses.success(estimateService.updateEstimateItem(estimateItemId, request))
        );
    }
    @PutMapping("/{estimateId}/{status}")
    public ResponseEntity<ApiResponse<EstimateRespondDto>> updateEstimateApprove(@PathVariable Integer estimateId,@PathVariable EstimateEnum status){
        return ResponseEntity.ok(
                ApiResponses.success(estimateService.updateEstimateStatus(estimateId,status))
        );
    }
    /** "work-category" giữ lại cho client cũ; danh sách nay là danh mục phụ tùng/dịch vụ. */
    @GetMapping({"/item-category/all", "/work-category/all"})
    public ResponseEntity<ApiResponse<List<ItemCateDto>>> getItemCateList(){
        List<ItemCateDto> itemCateDtos = estimateService.getItemCateList();
        return ResponseEntity.ok(ApiResponses.success(itemCateDtos));
    }

    @PostMapping("/{estimateId}/stock-allocation")
    public ResponseEntity<ApiResponse<List<StockAllocationDto>>> createStockAllocation(@PathVariable Integer estimateId,                                                                                       @AuthenticationPrincipal StaffPrincipal principal){
        return ResponseEntity.ok(
                ApiResponses.success(stockAllocationService.createStockAllocation(estimateId,principal.getStaffId())));
    }
    @PutMapping("/{estimateId}/stock-allocation/update")
    public ResponseEntity<ApiResponse<List<StockAllocationDto>>> updateStockAllocation(@PathVariable Integer estimateId,                                                                                       @AuthenticationPrincipal StaffPrincipal principal
    ,@RequestBody List<StockAllocationDto> stockAllocationDtos){
        return ResponseEntity.ok(
                ApiResponses.success(stockAllocationService.updateStockAllocation(estimateId,principal.getStaffId(),stockAllocationDtos)));
    }
    /** Chốt kho xuất hàng cho các dòng báo giá lập trên tồn toàn hệ thống (bước xác nhận / giữ hàng). */
    @PutMapping("/{estimateId}/item-warehouses")
    public ResponseEntity<ApiResponse<Void>> assignItemWarehouses(@PathVariable Integer estimateId,
                                                                  @RequestBody List<AssignItemWarehouseReqDto> requests) {
        estimateService.assignItemWarehouses(estimateId, requests);
        return ResponseEntity.ok(ApiResponses.success(null));
    }
    @GetMapping("/{estimateId}/stock-allocation-get")
    public ResponseEntity<ApiResponse<List<EstimateViaAllocationDto>>> getStockAllocationByEstimateId(@PathVariable Integer estimateId){
        return ResponseEntity.ok(
                ApiResponses.success(stockAllocationService.getEstimateToAllocation(estimateId)));
    }

    @PutMapping("/{promotionId}/apply-promotion/{estimateId}")
    public ResponseEntity<ApiResponse<EstimateRespondDto>> applyPromotion(@PathVariable Integer promotionId,@PathVariable Integer estimateId,@RequestParam(required = false) String promotionCode){
        EstimateRespondDto estimate = estimateService.applyPromotionToEstimate(promotionId,estimateId,promotionCode);
        return ResponseEntity.ok(ApiResponses.success(estimate));
    }
    @PutMapping("/{promotionId}/unapply-promotion/{estimateId}")
    public ResponseEntity<ApiResponse<EstimateRespondDto>> unapplyPromotion(@PathVariable Integer promotionId,@PathVariable Integer estimateId,@RequestParam(required = false) String promotionCode){
        EstimateRespondDto estimate = estimateService.unapplyPromotionToEstimate(promotionId,estimateId,promotionCode);
        return ResponseEntity.ok(ApiResponses.success(estimate));
    }

    @GetMapping("/{estimateId}/commissions")
    public ResponseEntity<ApiResponse<List<CommissionAllocationDto>>> getCommissions(@PathVariable Integer estimateId) {
        return ResponseEntity.ok(
                ApiResponses.success(commissionAllocationService.getByEstimateId(estimateId))
        );
    }

    /** Ghi đè toàn bộ hoa hồng của phiếu; gửi danh sách rỗng để xóa hết. */
    @PutMapping("/{estimateId}/commissions")
    public ResponseEntity<ApiResponse<List<CommissionAllocationDto>>> replaceCommissions(
            @PathVariable Integer estimateId,
            @RequestBody List<CommissionAllocationDto> request,
            @AuthenticationPrincipal StaffPrincipal principal) {
        Integer staffId = principal != null ? principal.getStaffId() : null;
        return ResponseEntity.ok(
                ApiResponses.success(commissionAllocationService.replaceForEstimate(estimateId, request, staffId))
        );
    }

    /**
     * Áp lại markup cho toàn phiếu. Gửi configId để dùng cấu hình có sẵn,
     * hoặc manualMarkupMultiplier để dùng hệ số gõ tay.
     */
    @PutMapping("/{estimateId}/apply-fallback-pricing")
    public ResponseEntity<ApiResponse<EstimateRespondDto>> applyFallbackPricing(
            @PathVariable Integer estimateId,
            @RequestParam(required = false) Integer configId,
            @RequestParam(required = false) java.math.BigDecimal manualMarkupMultiplier) {
        return ResponseEntity.ok(
                ApiResponses.success(estimateService.applyFallbackPricingToEstimate(
                        estimateId, configId, manualMarkupMultiplier))
        );
    }
}
