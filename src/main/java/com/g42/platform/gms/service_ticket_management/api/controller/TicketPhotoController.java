package com.g42.platform.gms.service_ticket_management.api.controller;

import com.g42.platform.gms.billing.infrastructure.repository.PaymentProofJpaRepo;
import com.g42.platform.gms.common.dto.ApiResponse;
import com.g42.platform.gms.common.dto.ApiResponses;
import com.g42.platform.gms.service_ticket_management.api.dto.manage.TicketPhotoDto;
import com.g42.platform.gms.service_ticket_management.domain.enums.PhotoCategory;
import com.g42.platform.gms.service_ticket_management.infrastructure.entity.VehicleConditionPhotoJpa;
import com.g42.platform.gms.service_ticket_management.infrastructure.repository.VehicleConditionPhotoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ảnh của nhiều phiếu dịch vụ một lượt: chứng từ thanh toán + ảnh xe lúc tiếp nhận.
 *
 * <p>Danh bạ khách hàng có nút "Hiện ảnh" dưới lịch sử phiếu — tra lại một xe đã làm gì thì xem
 * luôn ảnh để đối chiếu với thông tin đã nhập, không phải mở từng phiếu.
 */
@RestController
@RequestMapping("/api/service-ticket/photos")
@RequiredArgsConstructor
public class TicketPhotoController {

    /** Một khách nhiều năm cũng chỉ vài chục phiếu; chặn trên để không ai gọi cả bảng. */
    private static final int MAX_TICKETS = 300;

    private static final Map<PhotoCategory, String> CATEGORY_LABEL = Map.of(
            PhotoCategory.FRONT, "Mặt trước",
            PhotoCategory.BACK, "Mặt sau",
            PhotoCategory.LEFT, "Bên trái",
            PhotoCategory.RIGHT, "Bên phải",
            PhotoCategory.TOP, "Nóc xe",
            PhotoCategory.BOTTOM, "Gầm xe",
            PhotoCategory.OVERALL, "Toàn cảnh",
            PhotoCategory.LICENSE_PLATE, "Biển số",
            PhotoCategory.ODOMETER, "Đồng hồ km",
            PhotoCategory.DAMAGE, "Hư hỏng");

    private final PaymentProofJpaRepo paymentProofJpaRepo;
    private final VehicleConditionPhotoRepository vehicleConditionPhotoRepository;

    @GetMapping
    @PreAuthorize("isAuthenticated() and !hasRole('CUSTOMER')")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<TicketPhotoDto>>> list(@RequestParam List<Integer> ticketIds) {
        Set<Integer> ids = new LinkedHashSet<>();
        for (Integer id : ticketIds) {
            if (id != null && id > 0) ids.add(id);
        }
        if (ids.size() > MAX_TICKETS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Mỗi lần chỉ xem ảnh được tối đa " + MAX_TICKETS + " phiếu.");
        }
        List<TicketPhotoDto> result = new ArrayList<>();
        if (ids.isEmpty()) return ResponseEntity.ok(ApiResponses.success(result));

        paymentProofJpaRepo.findByServiceTicketIdInOrderByServiceTicketIdAscCreatedAtAscPaymentProofIdAsc(ids)
                .forEach(p -> result.add(TicketPhotoDto.builder()
                        .serviceTicketId(p.getServiceTicketId())
                        .source(TicketPhotoDto.SOURCE_PROOF)
                        .mediaType(p.getMediaType())
                        .url(p.getUrl())
                        .label(p.getFileName() != null ? p.getFileName() : "Chứng từ")
                        .build()));

        vehicleConditionPhotoRepository.findByServiceTicketIdIn(ids).stream()
                .sorted(Comparator.comparing(VehicleConditionPhotoJpa::getServiceTicketId)
                        .thenComparing(VehicleConditionPhotoJpa::getPhotoId))
                .forEach(p -> {
                    String label = CATEGORY_LABEL.getOrDefault(p.getCategory(), "Ảnh tiếp nhận");
                    if (p.getDescription() != null && !p.getDescription().isBlank()) {
                        label = label + ": " + p.getDescription().trim();
                    }
                    result.add(TicketPhotoDto.builder()
                            .serviceTicketId(p.getServiceTicketId())
                            .source(TicketPhotoDto.SOURCE_CHECK_IN)
                            .mediaType("IMAGE")
                            .url(p.getPhotoUrl())
                            .label(label)
                            .build());
                });
        return ResponseEntity.ok(ApiResponses.success(result));
    }
}
