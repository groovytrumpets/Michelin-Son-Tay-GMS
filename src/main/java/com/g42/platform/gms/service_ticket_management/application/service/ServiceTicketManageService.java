package com.g42.platform.gms.service_ticket_management.application.service;


import com.g42.platform.gms.auth.api.internal.CustomerInternalApi;
import com.g42.platform.gms.auth.entity.CustomerProfile;
import com.g42.platform.gms.auth.entity.StaffProfile;
import com.g42.platform.gms.auth.repository.CustomerProfileRepository;
import com.g42.platform.gms.auth.repository.StaffProfileRepo;
import com.g42.platform.gms.booking.customer.domain.entity.Booking;
import com.g42.platform.gms.branch.service.BranchDirectory;
import com.g42.platform.gms.booking.customer.domain.repository.BookingRepository;
import com.g42.platform.gms.catalog.infrastructure.repository.CatalogItemRepository;
import com.g42.platform.gms.common.service.ExcelService;
import com.g42.platform.gms.billing.domain.entity.ServiceBill;
import com.g42.platform.gms.billing.domain.repository.BillingRepository;
import com.g42.platform.gms.dashboard.application.service.StaffNotifyService;
import com.g42.platform.gms.estimation.api.dto.UsedEstimateItemDto;
import com.g42.platform.gms.estimation.api.internal.EstimateInternalApi;
import com.g42.platform.gms.estimation.domain.entity.Estimate;
import com.g42.platform.gms.service_ticket_management.api.dto.manage.UsedItemHistoryResponse;
import com.g42.platform.gms.service_ticket_management.api.dto.manage.ServiceQueueResponse;
import com.g42.platform.gms.service_ticket_management.api.dto.manage.ServiceTicketDetailResponse;
import com.g42.platform.gms.service_ticket_management.api.dto.manage.ServiceTicketListResponse;
import com.g42.platform.gms.service_ticket_management.api.mapper.ServiceTicketDtoMapper;
import com.g42.platform.gms.service_ticket_management.domain.entity.SafetyInspection;
import com.g42.platform.gms.service_ticket_management.domain.enums.TicketStatus;
import com.g42.platform.gms.service_ticket_management.domain.enums.TicketType;
import com.g42.platform.gms.service_ticket_management.domain.entity.OdometerReading;
import com.g42.platform.gms.service_ticket_management.domain.entity.ServiceTicket;
import com.g42.platform.gms.service_ticket_management.domain.entity.VehicleConditionPhoto;
import com.g42.platform.gms.service_ticket_management.domain.exception.AssignmentErrorCode;
import com.g42.platform.gms.service_ticket_management.domain.exception.AssignmentException;
import com.g42.platform.gms.service_ticket_management.domain.exception.CheckInException;
import com.g42.platform.gms.service_ticket_management.domain.repository.OdometerReadingRepo;
import com.g42.platform.gms.service_ticket_management.domain.repository.ServiceTicketRepo;
import com.g42.platform.gms.service_ticket_management.domain.repository.VehicleConditionPhotoRepo;
import com.g42.platform.gms.service_ticket_management.api.mapper.ServiceTicketListMapper;
import com.g42.platform.gms.service_ticket_management.api.mapper.ServiceTicketDetailMapper;
import com.g42.platform.gms.vehicle.api.internal.VehicleInternalApi;
import com.g42.platform.gms.vehicle.entity.Vehicle;
import com.g42.platform.gms.vehicle.repository.VehicleRepository;
import com.g42.platform.gms.warehouse.domain.enums.AllocationStatus;
import com.g42.platform.gms.warehouse.domain.enums.StockIssueStatus;
import com.g42.platform.gms.warehouse.infrastructure.entity.StockAllocationJpa;
import com.g42.platform.gms.warehouse.infrastructure.entity.StockIssueJpa;
import com.g42.platform.gms.warehouse.infrastructure.repository.StockAllocationJpaRepo;
import com.g42.platform.gms.warehouse.infrastructure.repository.StockIssueJpaRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;


/**
 * Service for managing service tickets (receptionist view).
 * Tương tự BookingManageService trong booking_management package.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServiceTicketManageService {

    private final ServiceTicketRepo serviceTicketRepo;
    private final CustomerProfileRepository customerRepository;
    private final VehicleRepository vehicleRepository;
    private final BookingRepository bookingRepository;
    private final CatalogItemRepository catalogRepository;
    private final OdometerReadingRepo odometerRepo;
    private final VehicleConditionPhotoRepo photoRepo;
    private final StaffProfileRepo staffRepository;
    private final ServiceTicketListMapper listMapper;
    private final ServiceTicketDetailMapper detailMapper;
    private final TicketAssignmentService ticketAssignmentService;
    private final ServiceTicketDtoMapper serviceTicketDtoMapper;
    private final BillingRepository billingRepository;
    private final CustomerInternalApi customerInternalApi;
    private final VehicleInternalApi vehicleInternalApi;
    private final EstimateInternalApi estimateInternalApi;
    private final SafetyInspectionService safetyInspectionService;
    private final StockIssueJpaRepo stockIssueJpaRepo;
    private final StockAllocationJpaRepo stockAllocationJpaRepo;
    private final StaffNotifyService staffNotifyService;
    private final BranchDirectory branchDirectory;
    private final com.g42.platform.gms.billing.infrastructure.repository.ServiceBillJpaRepo serviceBillJpaRepo;

    /**
     * Get paginated list of service tickets with filters.
     *
     * @param page Page number (0-indexed)
     * @param size Page size
     * @param date Filter by received date
     * @param status Filter by ticket status
     * @param search Search by ticket code, customer name, phone, or license plate
     * @return Page of ServiceTicketListResponse
     */
    @Transactional(readOnly = true)
    public Page<ServiceTicketListResponse> getServiceTicketList(
            int page,
            int size,
            LocalDate date,
            TicketStatus status,
            String search,
            TicketType ticketType,
            Boolean walkIn,
            Integer branchId) {

        log.info("Getting service ticket list: page={}, size={}, date={}, status={}, search={}, ticketType={}, walkIn={}",
                page, size, date, status, search, ticketType, walkIn);

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "receivedAt"));


        Page<ServiceTicket> ticketPage = serviceTicketRepo.findAll(status, date, search, ticketType, walkIn, branchId, pageable);
        return ticketPage.map(this::mapToListResponse);
    }


    /**
     * Get paginated list of service tickets assigned to a specific staff.
     */
    @Transactional(readOnly = true)
    public Page<ServiceTicketListResponse> getServiceTicketListByAssignedStaff(
            Integer staffId,
            int page,
            int size,
            LocalDate date,
            TicketStatus status,
            String search) {


        log.info(
                "Getting assigned service ticket list: staffId={}, page={}, size={}, date={}, status={}, search={}",
                staffId, page, size, date, status, search
        );


        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "receivedAt"));
        Page<ServiceTicket> ticketPage = serviceTicketRepo.findByAssignedStaff(staffId, status, date, search, pageable);
        return ticketPage.map(this::mapToListResponse);
    }


    private ServiceTicketListResponse mapToListResponse(ServiceTicket ticket) {
        CustomerProfile customer = customerRepository.findById(ticket.getCustomerId()).orElse(null);
        // Phiếu bán linh kiện (PARTS_SALE) không gắn xe
        Vehicle vehicle = ticket.getVehicleId() != null
                ? vehicleRepository.findById(ticket.getVehicleId()).orElse(null)
                : null;


        Booking booking = null;
        if (ticket.getBookingId() != null) {
            booking = bookingRepository.findById(ticket.getBookingId()).orElse(null);
        }


        ServiceTicketListResponse response = listMapper.toManageListResponse(ticket, customer, vehicle, booking);
        // Phiếu bán khách lẻ: hồ sơ gắn vào là hồ sơ dùng chung "Khách lẻ", người mua
        // thật chỉ có trên phiếu nên phải thay vào đây, nếu không cả màn quản lý sẽ
        // toàn một cái tên giống nhau.
        if (Boolean.TRUE.equals(ticket.getIsWalkIn())) {
            response.setIsWalkIn(true);
            response.setCustomerName(ticket.getWalkInName());
            response.setCustomerPhone(ticket.getWalkInPhone());
        }
        ServiceBill bill = billingRepository.getBillingByServiceTicket(ticket.getServiceTicketId());
        response.setHasBill(bill != null);
        response.setBillId(bill != null ? bill.getBillId() : null);
        return response;
    }

    /**
     * Sửa xưởng của phiếu. Chỉ là thông tin ghi nhận (kho, nhân viên dùng chung) nên đổi
     * được ở mọi trạng thái, kể cả phiếu đã thu tiền — báo cáo theo xưởng đọc lại ngay.
     */
    @Transactional
    public ServiceTicketDetailResponse changeBranch(String ticketCode, Integer branchId) {
        ServiceTicket ticket = serviceTicketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new CheckInException("Không tìm thấy service ticket: " + ticketCode));
        if (!branchDirectory.isUsable(branchId)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Xưởng không tồn tại hoặc đã bị ẩn.");
        }
        serviceTicketRepo.updateBranch(ticket.getServiceTicketId(), branchId);
        return getServiceTicketDetail(ticketCode);
    }

    @Transactional(readOnly = true)
    public ServiceTicketDetailResponse getServiceTicketDetail(String ticketCode) {
        log.info("Getting service ticket detail: {}", ticketCode);


        ServiceTicket ticket = serviceTicketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new CheckInException("Không tìm thấy service ticket: " + ticketCode));


        ServiceTicketDetailResponse response = new ServiceTicketDetailResponse();


        response.setServiceTicketId(ticket.getServiceTicketId());
        response.setTicketCode(ticket.getTicketCode());
        Estimate latestEstimate = estimateInternalApi.findLatestByServiceTicketId(ticket.getServiceTicketId());
        if (latestEstimate != null) {
            response.setEstimateId(latestEstimate.getId());
        }
        response.setTicketStatus(ticket.getTicketStatus());
        response.setBranchId(ticket.getBranchId());
        response.setBranchName(BranchDirectory.nameFor(ticket.getBranchId()));
        response.setTicketType(ticket.getTicketType());
        response.setCustomerRequest(ticket.getCustomerRequest());
        response.setCheckInNotes(ticket.getCheckInNotes());
        response.setReceivedAt(ticket.getReceivedAt());
        response.setDeliveredAt(ticket.getDeliveredAt());
        response.setEstimatedDeliveryAt(ticket.getEstimatedDeliveryAt());
        response.setCreatedAt(ticket.getCreatedAt());
        response.setUpdatedAt(ticket.getUpdatedAt());
        response.setImmutable(ticket.getImmutable());
        response.setSafetyInspectionEnabled(ticket.getSafetyInspectionEnabled());
        response.setEntryMode(ticket.getEntryMode());
        response.setBackfillKind(ticket.getBackfillKind());
        response.setBackfillReviewStatus(ticket.getBackfillReviewStatus());
        response.setBackfillParentTicketId(ticket.getBackfillParentTicketId());
        response.setBackfillReason(ticket.getBackfillReason());
        response.setCancelReason(ticket.getCancelReason());
        response.setCancelledAt(ticket.getCancelledAt());
        response.setCancelledBy(ticket.getCancelledBy());
        if (ticket.getCancelledBy() != null) {
            staffRepository.findById(ticket.getCancelledBy())
                    .ifPresent(s -> response.setCancelledByName(s.getFullName()));
        }
        response.setDuplicateOfTicketId(ticket.getDuplicateOfTicketId());
        if (ticket.getDuplicateOfTicketId() != null) {
            ServiceTicket original = serviceTicketRepo.findByServiceTicketId(ticket.getDuplicateOfTicketId());
            if (original != null) {
                response.setDuplicateOfTicketCode(original.getTicketCode());
            }
        }

        // Customer info
        CustomerProfile customer = customerRepository.findById(ticket.getCustomerId())
                .orElseThrow(() -> new CheckInException("Không tìm thấy khách hàng"));
        response.setCustomer(detailMapper.toManageCustomerInfo(customer));
        // Phiếu bán khách lẻ: hiện tên/SĐT ghi trên phiếu thay cho hồ sơ dùng chung
        if (Boolean.TRUE.equals(ticket.getIsWalkIn())) {
            response.setIsWalkIn(true);
            response.setWalkInAddress(ticket.getWalkInAddress());
            if (response.getCustomer() != null) {
                response.getCustomer().setFullName(ticket.getWalkInName());
                response.getCustomer().setPhone(ticket.getWalkInPhone());
                response.getCustomer().setEmail(null);
            }
        }

        // Vehicle info — phiếu bán linh kiện (PARTS_SALE) không gắn xe
        if (ticket.getVehicleId() != null) {
            Vehicle vehicle = vehicleRepository.findById(ticket.getVehicleId())
                    .orElseThrow(() -> new CheckInException("Không tìm thấy xe"));
            response.setVehicle(detailMapper.toManageVehicleInfo(vehicle));
        }

        // Booking info
        if (ticket.getBookingId() != null) {
            Booking booking = bookingRepository.findById(ticket.getBookingId()).orElse(null);
            if (booking != null) {
                response.setBooking(detailMapper.toManageBookingInfo(booking));
                response.setServiceCategory(booking.getServiceCategory());
                response.setIsGuest(booking.getIsGuest());

                // Services
                if (booking.getCatalogItemIds() != null) {
                    List<com.g42.platform.gms.booking.customer.infrastructure.entity.CatalogItemJpaEntity> catalogItems =
                            catalogRepository.findAllById(booking.getCatalogItemIds());
                    response.setServices(detailMapper.toManageServiceInfoList(catalogItems));
                }
            }
        }

        // Odometer: số km ghi cho CHÍNH phiếu này; phiếu chưa có thì mới lấy lần đo mới nhất của xe.
        // Trước đây luôn lấy lần mới nhất của xe nên mở một phiếu cũ thấy số km của lần sau, in ra sai.
        if (ticket.getVehicleId() != null) {
            Integer ownReading = odometerRepo.findByServiceTicketId(ticket.getServiceTicketId()).stream()
                    .map(OdometerReading::getReading)
                    .filter(java.util.Objects::nonNull)
                    .findFirst()
                    .orElse(null);
            if (ownReading != null) {
                response.setOdometerReading(ownReading);
            } else {
                odometerRepo.findLatestByVehicleId(ticket.getVehicleId())
                        .ifPresent(latest -> response.setOdometerReading(latest.getReading()));
            }
        }

        // Photos
        List<VehicleConditionPhoto> photos = photoRepo.findByServiceTicketId(ticket.getServiceTicketId());
        response.setPhotos(detailMapper.toManagePhotoInfoList(photos));


        // Staff info
        if (ticket.getCreatedBy() != null) {
            response.setCreatedBy(ticket.getCreatedBy());
            Optional<StaffProfile> staff = staffRepository.findById(ticket.getCreatedBy());
            if (staff.isPresent()) {
                response.setCreatedByName(staff.get().getFullName());
            }
        }

        // Advisor info — lấy từ assignment
        List<com.g42.platform.gms.service_ticket_management.api.dto.assign.AssignStaffDto> assignments =
                ticketAssignmentService.getAssignments(ticket.getServiceTicketId());
        assignments.stream()
                .filter(a -> "ADVISOR".equals(a.getRoleInTicket()))
                .filter(a -> "PENDING".equals(a.getStatus()) || "ACTIVE".equals(a.getStatus()))
                .findFirst()
                .ifPresent(a -> {
                    response.setAdvisorId(a.getStaffId());
                    response.setAdvisorName(a.getFullName());
                });

        // Warehouse status info for advisor UI gating
        List<StockIssueJpa> stockIssues = stockIssueJpaRepo.findByServiceTicketId(ticket.getServiceTicketId());
        boolean hasDraftStockIssue = stockIssues.stream()
            .anyMatch(issue -> issue.getStatus() == StockIssueStatus.DRAFT);
        boolean hasConfirmedStockIssue = stockIssues.stream()
            .anyMatch(issue -> issue.getStatus() == StockIssueStatus.CONFIRMED);

        List<StockAllocationJpa> allocations = stockAllocationJpaRepo.findByServiceTicketId(ticket.getServiceTicketId());
        int reservedAllocationCount = (int) allocations.stream()
            .filter(allocation -> allocation.getStatus() == AllocationStatus.RESERVED)
            .count();
        int pendingIssueRequestAllocationCount = (int) allocations.stream()
            .filter(allocation -> allocation.getStatus() == AllocationStatus.RESERVED)
            .filter(allocation -> allocation.getIssueId() == null)
            .count();
        int committedAllocationCount = (int) allocations.stream()
            .filter(allocation -> allocation.getStatus() == AllocationStatus.COMMITTED)
            .count();

        response.setHasDraftStockIssue(hasDraftStockIssue);
        response.setHasConfirmedStockIssue(hasConfirmedStockIssue);

        ServiceBill bill = billingRepository.getBillingByServiceTicket(ticket.getServiceTicketId());
        response.setHasBill(bill != null);
        response.setBillId(bill != null ? bill.getBillId() : null);

        response.setReservedAllocationCount(reservedAllocationCount);
        response.setPendingIssueRequestAllocationCount(pendingIssueRequestAllocationCount);
        response.setCanRequestIssueDraft(pendingIssueRequestAllocationCount > 0);
        response.setCommittedAllocationCount(committedAllocationCount);
        response.setWarehouseReadyForRepair(hasConfirmedStockIssue && committedAllocationCount > 0);


        log.info("Service ticket detail retrieved: {}", ticketCode);
        return response;
    }


    /**
     * Lễ tân xác nhận thanh toán — COMPLETED → PAID.
     * TODO: implement phần thanh toán + ZNS trigger sau.
     */
    @Transactional
    public ServiceTicketDetailResponse completeTicket(String ticketCode) {
        log.info("Receptionist completing ticket: {}", ticketCode);


        ServiceTicket ticket = serviceTicketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new CheckInException("Không tìm thấy service ticket: " + ticketCode));


        if (ticket.getTicketStatus() != TicketStatus.COMPLETED) {
            throw new CheckInException("Chỉ có thể xác nhận thanh toán khi phiếu đang COMPLETED. Hiện tại: " + ticket.getTicketStatus());
        }


        ticket.setTicketStatus(TicketStatus.PAID);
        ticket.setDeliveredAt(java.time.LocalDateTime.now());
        ticket.setUpdatedAt(java.time.LocalDateTime.now());
        serviceTicketRepo.save(ticket);


        // Mark all assignments as DONE when ticket is paid
        markAssignmentsDone(ticket.getServiceTicketId());


        // TODO: trigger ZNS feedback notification here
        log.info("Ticket {} → PAID", ticketCode);

        return getServiceTicketDetail(ticketCode);
    }

    /**
     * Advisor/lễ tân đặt thời gian hẹn lấy xe dự kiến.
     * Lưu vào estimated_delivery_at.
     */
    @Transactional
    public ServiceTicketDetailResponse setEstimatedDelivery(String ticketCode, LocalDateTime estimatedDeliveryAt) {
        ServiceTicket ticket = serviceTicketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new CheckInException("Không tìm thấy service ticket: " + ticketCode));
        ticket.setEstimatedDeliveryAt(estimatedDeliveryAt);
        ticket.setUpdatedAt(LocalDateTime.now());
        serviceTicketRepo.save(ticket);
        log.info("Ticket {} → estimatedDeliveryAt={}", ticketCode, estimatedDeliveryAt);
        return getServiceTicketDetail(ticketCode);
    }

    /**
     * Lễ tân xác nhận khách đã lấy xe thật sự.
     * Update delivered_at = now().
     */
    @Transactional
    public ServiceTicketDetailResponse confirmDelivered(String ticketCode) {
        ServiceTicket ticket = serviceTicketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new CheckInException("Không tìm thấy service ticket: " + ticketCode));
        ticket.setDeliveredAt(LocalDateTime.now());
        ticket.setUpdatedAt(LocalDateTime.now());
        serviceTicketRepo.save(ticket);
        log.info("Ticket {} → deliveredAt={}", ticketCode, ticket.getDeliveredAt());
        return getServiceTicketDetail(ticketCode);
    }


    /**
     * Lễ tân thay đổi advisor cho ticket.
     * Điều kiện: ticket phải DRAFT và advisor hiện tại phải PENDING (chưa bắt đầu làm việc).
     */
    @Transactional
    public ServiceTicketDetailResponse changeAdvisor(String ticketCode, Integer newAdvisorId, String note) {
        log.info("Receptionist changing advisor for ticket: {}, newAdvisorId: {}", ticketCode, newAdvisorId);

        ServiceTicket ticket = serviceTicketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new CheckInException("Không tìm thấy service ticket: " + ticketCode));

        if (ticket.getTicketStatus() != TicketStatus.CREATED) {
            throw new CheckInException("Lễ tân chỉ được đổi advisor khi phiếu đang CREATED. Hiện tại: " + ticket.getTicketStatus());
        }

        // Delegate sang TicketAssignmentService — sẽ validate advisor PENDING bên trong
        ticketAssignmentService.changeAdvisor(ticket.getServiceTicketId(), newAdvisorId, note);

        log.info("Advisor changed successfully for ticket: {}", ticketCode);
        String customerInfo = "";
        if (ticket.getCustomerId() != null) {
            var customerOpt = customerRepository.findById(ticket.getCustomerId());
            if (customerOpt.isPresent()) {
                var c = customerOpt.get();
                customerInfo = " - KH: " + c.getFullName() + " (" + c.getPhone() + ")";
            }
        }
        staffNotifyService.createNotificationAssignAuto(
            newAdvisorId,
            "Đã được giao phiếu: " + ticketCode + customerInfo,
            "Đã được giao phiếu: " + ticketCode + customerInfo + "; Vui lòng mở trang Điều phối dịch vụ để xác nhận!",
            newAdvisorId,
            null
        );
        return getServiceTicketDetail(ticketCode);
    }


    /**
     * Đánh dấu assignments hoàn thành khi ticket được thanh toán.
     */
    @Transactional
    public void markAssignmentsDone(Integer ticketId) {
        ticketAssignmentService.markAssignmentDone(ticketId);
    }

    public List<ServiceQueueResponse> setswapQueueByServiceTicketIds(Integer serviceTicketId1, Integer serviceTicketId2) {
        ServiceTicket serviceTicket1 = serviceTicketRepo.findByServiceTicketId(serviceTicketId1);
        ServiceTicket serviceTicket2 = serviceTicketRepo.findByServiceTicketId(serviceTicketId2);
        compare2serviceTicket(serviceTicket1,serviceTicket2);
        Integer swap = serviceTicket1.getQueueNumber();
        serviceTicket1.setQueueNumber(serviceTicket2.getQueueNumber());
        serviceTicket2.setQueueNumber(swap);
        serviceTicketRepo.save(serviceTicket1);
        serviceTicketRepo.save(serviceTicket2);
        return getServiceTicketsByDate(serviceTicket1.getReceivedAt());
    }

    private List<ServiceQueueResponse> getServiceTicketsByDate(LocalDateTime receivedAt) {
        List<ServiceTicket> serviceTickets = serviceTicketRepo.findAllByDate(receivedAt);
        return serviceTickets.stream().map(serviceTicketDtoMapper::toQueueDto).toList();
    }

    private void compare2serviceTicket(ServiceTicket serviceTicket1, ServiceTicket serviceTicket2) {
        //todo: check validate service ticket
        if (!serviceTicket1.getReceivedAt().toLocalDate().equals(serviceTicket2.getReceivedAt().toLocalDate())) {
            throw new AssignmentException("Swap service ticket not match create Date", AssignmentErrorCode.INVALID_SERVICE_TICKET_ID);
        }
        if (serviceTicket1.getQueueNumber()==null || serviceTicket2.getQueueNumber()==null) {
            throw new AssignmentException("Swap service ticket queue null", AssignmentErrorCode.INVALID_SERVICE_TICKET_ID);
        }
    }

    @Transactional
    public ServiceTicketListResponse updateServiceTicketStatus(Integer serviceTicketId, TicketStatus status) {
        if (status == null) {
            throw new CheckInException("Thiếu trạng thái cần chuyển.");
        }
        ServiceTicket serviceTicket = serviceTicketId == null ? null : serviceTicketRepo.findByServiceTicketId(serviceTicketId);
        if (serviceTicket == null) {
            throw new CheckInException("Không tìm thấy phiếu dịch vụ #" + serviceTicketId + ".");
        }
        com.g42.platform.gms.service_ticket_management.domain.entity.BackfillGuard.requireNotUnapprovedBackfill(serviceTicket);
        // Gọi lại đúng trạng thái đang có (VD màn thanh toán đặt PAID sau khi thu tiền đã tự chuyển PAID)
        if (serviceTicket.getTicketStatus() == status) {
            return serviceTicketDtoMapper.toDto(serviceTicket);
        }
        validateManualStatusChange(serviceTicket, status);
        serviceTicket.setTicketStatus(status);
        ServiceTicket savedServiceTicket = serviceTicketRepo.save(serviceTicket);
        return serviceTicketDtoMapper.toDto(savedServiceTicket);
    }

    /** Trạng thái mà nút "Hủy phiếu dịch vụ" thường được phép huỷ (khớp ServiceTicketDetail.jsx). */
    private static final java.util.Set<TicketStatus> NORMAL_CANCELLABLE = java.util.EnumSet.of(
            TicketStatus.CREATED, TicketStatus.INSPECTING, TicketStatus.INSPECTED,
            TicketStatus.ESTIMATED, TicketStatus.PENDING, TicketStatus.REPAIRING);

    /**
     * Rào chắn của PUT /api/service-ticket/manage/{id}/{status}.
     *
     * <p>Endpoint này là "đặt thẳng trạng thái" — FE dùng nó cho cả bước tiến lẫn hoàn tác (huỷ
     * thêm dịch vụ, huỷ tạo bản báo giá mới...), nên không ép theo một sơ đồ chuyển trạng thái chặt.
     * Trước đây nó không kiểm tra gì: gọi thẳng API là chuyển được phiếu ĐÃ THANH TOÁN sang
     * CANCELLED trong khi hoá đơn, tiền đã thu, hàng đã xuất vẫn còn nguyên — dữ liệu lệch nhau.
     * Giờ chặn đúng những chỗ làm hỏng dữ liệu:
     * <ul>
     *   <li>phiếu đã huỷ / đã thanh toán là trạng thái cuối, không đổi nữa;</li>
     *   <li>đặt PAID phải có hoá đơn đã thu tiền thật;</li>
     *   <li>đã lập hoá đơn (chưa huỷ) thì chỉ còn bước thu tiền;</li>
     *   <li>HOLDING chỉ màn bán phụ tùng đặt / huỷ (vì kèm giữ và nhả hàng);</li>
     *   <li>huỷ thường chỉ tới REPAIRING và khi phiếu không còn giữ / đã xuất hàng. Phiếu đã hoàn
     *       thành bị tạo trùng thì ADMIN dùng "Huỷ phiếu trùng" (DuplicateTicketCancelService).</li>
     * </ul>
     */
    private void validateManualStatusChange(ServiceTicket ticket, TicketStatus target) {
        TicketStatus current = ticket.getTicketStatus();
        String code = ticket.getTicketCode();
        if (current == TicketStatus.CANCELLED) {
            throw new CheckInException("Phiếu " + code + " đã bị huỷ — không đổi trạng thái được nữa.");
        }
        if (current == TicketStatus.PAID) {
            throw new CheckInException("Phiếu " + code + " đã thanh toán — không đổi trạng thái được nữa. "
                    + "Nếu phiếu bị tạo trùng, Admin dùng chức năng \"Huỷ phiếu trùng\".");
        }
        if (target == TicketStatus.HOLDING) {
            throw new CheckInException("Trạng thái giữ hàng chỉ được đặt ở màn Bán phụ tùng.");
        }
        if (current == TicketStatus.HOLDING && target == TicketStatus.CANCELLED) {
            throw new CheckInException("Phiếu " + code + " đang giữ hàng — huỷ ở màn Bán phụ tùng để nhả hàng về kho.");
        }

        List<com.g42.platform.gms.billing.infrastructure.entity.ServiceBillJpa> activeBills = serviceBillJpaRepo
                .findByServiceTicketIdIn(List.of(ticket.getServiceTicketId())).stream()
                .filter(b -> b.getPaymentStatus() != com.g42.platform.gms.billing.domain.enums.PaymentStatus.VOID)
                .toList();
        if (target == TicketStatus.PAID) {
            boolean paid = activeBills.stream()
                    .anyMatch(b -> b.getPaymentStatus() == com.g42.platform.gms.billing.domain.enums.PaymentStatus.PAID);
            if (!paid) {
                throw new CheckInException("Phiếu " + code + " chưa ghi nhận thu tiền — hãy thu tiền ở màn thanh toán, "
                        + "không đặt thẳng trạng thái \"Đã thanh toán\".");
            }
            return;
        }
        if (!activeBills.isEmpty()) {
            throw new CheckInException("Phiếu " + code + " đã lập hoá đơn — không đổi trạng thái được nữa, chỉ còn bước thu tiền.");
        }
        if (target == TicketStatus.CANCELLED) {
            if (!NORMAL_CANCELLABLE.contains(current)) {
                throw new CheckInException("Không thể huỷ phiếu " + code + " ở trạng thái " + current
                        + ". Phiếu đã hoàn thành bị tạo trùng thì Admin dùng chức năng \"Huỷ phiếu trùng\".");
            }
            requireNoActiveStock(ticket.getServiceTicketId(), code);
        }
    }

    /** Huỷ thường không tự hoàn kho: còn giữ / đã xuất hàng thì phải hoàn hàng về kho trước. */
    public void requireNoActiveStock(Integer serviceTicketId, String ticketCode) {
        boolean holdsStock = stockAllocationJpaRepo.findByServiceTicketId(serviceTicketId).stream()
                .anyMatch(a -> a.getStatus() == AllocationStatus.RESERVED || a.getStatus() == AllocationStatus.COMMITTED);
        if (holdsStock) {
            throw new CheckInException("Phiếu " + ticketCode + " đang giữ hoặc đã xuất hàng trong kho — "
                    + "cần hoàn hàng về kho trước khi huỷ.");
        }
    }
    @Transactional
    public byte[] exportTicketToExcel(LocalDate startDate, LocalDate endDate, TicketType ticketType){
        if (startDate == null) {
            startDate = LocalDate.of(2020, 1, 1);
        }
        if (endDate == null) {
            endDate = LocalDate.now();
        }
        LocalDateTime start = startDate.atStartOfDay();
        LocalDateTime end = endDate.atTime(23, 59, 59);
        List<ServiceTicket> serviceTickets = serviceTicketRepo.findBetween(start,end);
        if (ticketType != null) {
            serviceTickets = serviceTickets.stream()
                    .filter(t -> t.getTicketType() == ticketType)
                    .toList();
        }

        List<Integer> customerIds = serviceTickets.stream().map(ServiceTicket::getCustomerId).distinct().toList();
        List<Integer> vehicleIds = serviceTickets.stream().map(ServiceTicket::getVehicleId)
                .filter(id -> id != null).distinct().toList();
        List<Integer> ticketIds = serviceTickets.stream().map(ServiceTicket::getServiceTicketId).toList();

        List<CustomerProfile> customerProfiles = customerInternalApi.findAllByIds(customerIds);
        List<Vehicle> vehicles = vehicleInternalApi.findAllByIds(vehicleIds);
        List<Estimate> estimates = estimateInternalApi.findAllByServiceTicketId(ticketIds);

        Map<Integer, CustomerProfile> customerMap = customerProfiles.stream()
                .collect(Collectors.toMap(CustomerProfile::getCustomerId, c -> c));
        Map<Integer, Vehicle> vehicleMap = vehicles.stream()
                .collect(Collectors.toMap(Vehicle::getVehicleId, v -> v));
        Map<Integer, Estimate> estimateMap = estimates.stream()
                .collect(Collectors.toMap(
                        Estimate::getServiceTicketId,
                        e -> e,
                        (existing, replacement) -> replacement
                ));

        for (ServiceTicket ticket : serviceTickets) {

        }
        String[] headers={
                "STT",
                "Họ tên",
                "Số điện thoại",
                "Tổng tiền",
                "Note cầu của khách",
                "Biển số",
                "Hãng xe",
                "Kiểu xe",
                "Kilomet",
                "Ngày nhận xe",
                "Ngày giao xe",
                "Lưu ý",



        };
        int[] stt = {1};
        return ExcelService.exportToExcel(serviceTickets, headers, ticket -> {
            // Lấy thông tin từ Map
            CustomerProfile customer = customerMap.get(ticket.getCustomerId());
            Vehicle vehicle = vehicleMap.get(ticket.getVehicleId());
            Estimate estimate = estimateMap.get(ticket.getServiceTicketId());

            // Khởi tạo mảng Object có độ dài đúng 12 phần tử khớp với headers
            return new Object[]{
                    stt[0]++,                                                                   // 0: STT
                    customer != null ? customer.getFullName() : "",                             // 1: Họ tên
                    customer != null ? customer.getPhone() : "",                                // 2: SĐT
                    estimate != null ? estimate.getTotalPrice() : 0,                            // 3: Tổng tiền
                    ticket.getCustomerRequest() != null ? ticket.getCustomerRequest() : "",     // 4: Note
                    vehicle != null ? vehicle.getLicensePlate() : "",                           // 5: Biển số
                    vehicle != null ? vehicle.getBrand() : "",                                  // 6: Hãng xe
                    vehicle != null ? vehicle.getModel() : "",                                  // 7: Kiểu xe
                    "",                                                                         // 8: Kilomet (nếu có truy vấn odometer thì điền, không thì để rỗng)
                    ticket.getReceivedAt() != null ? ticket.getReceivedAt().toLocalDate() : "", // 9: Ngày nhận
                    ticket.getDeliveredAt() != null ? ticket.getDeliveredAt().toLocalDate() : "",// 10: Ngày giao
                    ticket.getCheckInNotes() != null ? ticket.getCheckInNotes() : ""            // 11: Lưu ý
            };
        });
    }

    public String getCustomerPerviousRecomment(Integer serviceTicketId) {
        ServiceTicket serviceTicket = serviceTicketRepo.findByServiceTicketId(serviceTicketId);
        CustomerProfile customerProfile = customerInternalApi.findById(serviceTicket.getCustomerId());
        /* todo: get previous custumer service ticket id */
        ServiceTicket previousTicket = serviceTicketRepo.findPerviousCustomerService(customerProfile.getCustomerId(),serviceTicketId
        ,serviceTicket.getVehicleId());
        Integer previousId = previousTicket != null ? previousTicket.getServiceTicketId() : null;
        System.out.println("DEBUG: "+previousId);
        if (previousId != null) {
            //todo: get recomment
            SafetyInspection safetyInspection = safetyInspectionService.findByServiceTicketId(previousId);
            if (safetyInspection != null) {
            return safetyInspection.getGeneralNotes();
            }
        }
        return null;
    }

    public List<ServiceTicketListResponse> getServiceTicketsHistory(Integer customerId, Integer vehicleId) {
        if (customerId == null || vehicleId == null) {
            throw new AssignmentException("CustomerId or VehicleId are null!",AssignmentErrorCode.BAD_REQUEST);
        }
        List<ServiceTicket> serviceTickets = serviceTicketRepo.findByCustomerAndVehicle(customerId,vehicleId);
        return serviceTickets.stream().map(serviceTicketDtoMapper::toDto).toList();
    }
    public List<ServiceTicketListResponse> getBookedHistory(Integer customerId) {
        if (customerId == null) {
            throw new AssignmentException("CustomerId or VehicleId are null!",AssignmentErrorCode.BAD_REQUEST);
        }
        List<ServiceTicket> serviceTickets = serviceTicketRepo.findByCustomerId(customerId);
        return serviceTickets.stream().map(this::mapToListResponse).toList();
    }

    /** Số phiếu dịch vụ gần nhất được dùng để tổng hợp lịch sử phụ tùng/dịch vụ đã sử dụng. */
    private static final int USED_ITEMS_HISTORY_TICKET_LIMIT = 5;

    /**
     * Danh sách phụ tùng/dịch vụ khách đã sử dụng, tổng hợp từ bản báo giá mới nhất của N phiếu
     * dịch vụ gần nhất của khách hàng. Mỗi dòng kèm ticketCode để FE mở lại phiếu dịch vụ.
     */
    @Transactional(readOnly = true)
    public List<UsedItemHistoryResponse> getUsedItemsHistory(Integer customerId) {
        if (customerId == null) {
            throw new AssignmentException("CustomerId is null!", AssignmentErrorCode.BAD_REQUEST);
        }

        List<ServiceTicket> serviceTickets = serviceTicketRepo.findByCustomerId(customerId);
        if (serviceTickets.isEmpty()) {
            return List.of();
        }

        List<ServiceTicket> recentTickets = serviceTickets.stream()
                .sorted(Comparator.comparing(ServiceTicket::getReceivedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(USED_ITEMS_HISTORY_TICKET_LIMIT)
                .toList();

        Map<Integer, ServiceTicket> ticketById = recentTickets.stream()
                .collect(Collectors.toMap(ServiceTicket::getServiceTicketId, t -> t));

        List<UsedEstimateItemDto> items = estimateInternalApi.findUsedItemsHistoryByServiceTicketIds(
                new ArrayList<>(ticketById.keySet()));

        return items.stream()
                .map(item -> {
                    ServiceTicket ticket = ticketById.get(item.getServiceTicketId());
                    UsedItemHistoryResponse response = new UsedItemHistoryResponse();
                    response.setServiceTicketId(item.getServiceTicketId());
                    response.setTicketCode(ticket != null ? ticket.getTicketCode() : null);
                    response.setReceivedAt(ticket != null ? ticket.getReceivedAt() : null);
                    response.setItemName(item.getItemName());
                    response.setCategoryName(item.getCategoryName());
                    response.setQuantity(item.getQuantity());
                    response.setUnitPrice(item.getUnitPrice());
                    response.setFinalPrice(item.getFinalPrice());
                    response.setIsGift(item.getIsGift());
                    return response;
                })
                .sorted(Comparator.comparing(UsedItemHistoryResponse::getReceivedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }
}



