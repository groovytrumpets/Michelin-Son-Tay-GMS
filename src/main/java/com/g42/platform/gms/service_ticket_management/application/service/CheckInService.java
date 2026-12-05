package com.g42.platform.gms.service_ticket_management.application.service;

import com.g42.platform.gms.common.util.DayBounds;
import com.g42.platform.gms.auth.entity.CustomerProfile;
import com.g42.platform.gms.auth.repository.CustomerProfileRepository;
import com.g42.platform.gms.booking.customer.application.service.BookingService;
import com.g42.platform.gms.booking.customer.domain.entity.Booking;
import com.g42.platform.gms.booking.customer.domain.enums.BookingStatus;
import com.g42.platform.gms.booking.customer.domain.repository.BookingRepository;
import com.g42.platform.gms.catalog.infrastructure.repository.CatalogItemRepository;
import com.g42.platform.gms.common.constant.FileUploadConstants;
import com.g42.platform.gms.common.service.ImageUploadService;
import com.g42.platform.gms.dashboard.application.service.StaffNotifyService;
import com.g42.platform.gms.estimation.api.internal.EstimateInternalApi;
import com.g42.platform.gms.estimation.domain.entity.Estimate;
import com.g42.platform.gms.service_ticket_management.api.dto.assign.AssignStaffDto;
import com.g42.platform.gms.service_ticket_management.api.dto.checkin.*;
import com.g42.platform.gms.service_ticket_management.api.mapper.BookingLookupMapper;
import com.g42.platform.gms.service_ticket_management.api.mapper.PhotoResponseMapper;
import com.g42.platform.gms.service_ticket_management.api.mapper.ServiceTicketDtoMapper;
import com.g42.platform.gms.service_ticket_management.api.mapper.VehicleMapper;
import com.g42.platform.gms.service_ticket_management.domain.entity.OdometerReading;
import com.g42.platform.gms.service_ticket_management.domain.entity.ServiceTicket;
import com.g42.platform.gms.service_ticket_management.domain.entity.VehicleConditionPhoto;
import com.g42.platform.gms.service_ticket_management.domain.enums.InspectionStatus;
import com.g42.platform.gms.service_ticket_management.domain.enums.PhotoCategory;
import com.g42.platform.gms.service_ticket_management.domain.enums.TicketStatus;
import com.g42.platform.gms.service_ticket_management.domain.exception.CheckInException;
import com.g42.platform.gms.service_ticket_management.domain.repository.OdometerReadingRepo;
import com.g42.platform.gms.service_ticket_management.domain.repository.ServiceTicketRepo;
import com.g42.platform.gms.service_ticket_management.domain.repository.VehicleConditionPhotoRepo;
import com.g42.platform.gms.vehicle.entity.Vehicle;
import com.g42.platform.gms.vehicle.repository.VehicleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Service layer cho quy trình Check-in.
 * Xử lý business logic cho việc check-in xe (bước đầu tiên của service ticket lifecycle).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CheckInService {

    private final BookingService bookingService;
    private final BookingRepository bookingRepository;
    private final ServiceTicketService serviceTicketService;
    private final ServiceTicketRepo serviceTicketRepo;
    private final VehicleRepository vehicleRepository;
    private final CustomerProfileRepository customerRepository;
    private final VehicleConditionPhotoRepo photoRepo;
    private final OdometerReadingRepo odometerRepo;
    private final CatalogItemRepository catalogRepository;
    private final ImageUploadService imageUploadService;
    private final ServiceTicketDtoMapper serviceTicketDtoMapper;
    private final BookingLookupMapper bookingLookupMapper;
    private final VehicleMapper vehicleMapper;
    private final PhotoResponseMapper photoResponseMapper;
    private final SafetyInspectionService safetyInspectionService;
    private final TicketAssignmentService ticketAssignmentService;
    private final EstimateInternalApi estimateInternalApi;
    private final StaffNotifyService staffNotifyService;

    @Transactional(readOnly = true)
    public BookingLookupResponse lookupBooking(BookingLookupRequest request) {
        log.info("Looking up booking: {}", request.getBookingCode());

        Booking booking = bookingService.findByCode(request.getBookingCode());

        CustomerProfile customer = customerRepository.findById(booking.getCustomerId())
            .orElseThrow(() -> new CheckInException("Không tìm thấy thông tin khách hàng"));

        List<com.g42.platform.gms.booking.customer.infrastructure.entity.CatalogItemJpaEntity> catalogItems = new ArrayList<>();
        if (booking.getCatalogItemIds() != null && !booking.getCatalogItemIds().isEmpty()) {
            for (Integer catalogItemId : booking.getCatalogItemIds()) {
                catalogRepository.findById(catalogItemId).ifPresent(catalogItems::add);
            }
        }

        BookingLookupResponse response = bookingLookupMapper.toResponse(booking, customer);
        response.setServices(bookingLookupMapper.toServiceInfoList(catalogItems));
        serviceTicketRepo.findByBookingId(booking.getBookingId()).ifPresent(ticket -> {
            Estimate latestEstimate = estimateInternalApi.findLatestByServiceTicketId(ticket.getServiceTicketId());
            if (latestEstimate != null) {
                response.setEstimateId(latestEstimate.getId());
            }
        });

        log.info("Booking lookup successful: bookingId={}, customerId={}", booking.getBookingId(), customer.getCustomerId());
        return response;
    }

    @Transactional
    public CreateVehicleResponse createVehicle(CreateVehicleRequest request) {
        log.info("Creating new vehicle for customer: {}, licensePlate: {}",
            request.getCustomerId(), request.getLicensePlate());

        customerRepository.findById(request.getCustomerId())
            .orElseThrow(() -> new CheckInException("Không tìm thấy khách hàng"));

        // Trùng biển số với khách KHÁC là hợp lệ (xe dùng chung — changeset 039); chỉ chặn khi
        // chính khách này đã có xe mang biển đó, vì đó là nhập trùng.
        if (vehicleRepository.findByPlateForCustomer(request.getLicensePlate(), request.getCustomerId()).isPresent()) {
            throw new CheckInException("Khách hàng này đã có xe biển số " + request.getLicensePlate());
        }

        Vehicle vehicle = new Vehicle();
        vehicle.setLicensePlate(request.getLicensePlate());
        vehicle.setBrand(request.getMake());
        vehicle.setModel(request.getModel());
        vehicle.setManufactureYear(request.getYear());
        CustomerProfile customer = customerRepository.findById(request.getCustomerId())
            .orElseThrow(() -> new CheckInException("Không tìm thấy khách hàng"));
        vehicle.setCustomer(customer);

        vehicle = vehicleRepository.save(vehicle);
        log.info("Created new vehicle: vehicleId={}, licensePlate={}", vehicle.getVehicleId(), vehicle.getLicensePlate());

        return vehicleMapper.toCreateResponse(vehicle);
    }








    @Transactional
    public ServiceTicket createServiceTicket(Integer bookingId, Integer vehicleId, Integer customerId, Integer createdBy) {
        return serviceTicketService.createServiceTicket(bookingId, vehicleId, customerId, createdBy);
    }

    @Transactional(readOnly = true)
    public ServiceTicket findByTicketCode(String ticketCode) {
        return serviceTicketService.findByTicketCode(ticketCode);
    }

    @Transactional(readOnly = true)
    public CustomerVehiclesResponse getCustomerVehicles(Integer customerId) {
        log.info("Getting vehicles for customer: {}", customerId);

        customerRepository.findById(customerId)
            .orElseThrow(() -> new CheckInException("Không tìm thấy khách hàng"));

        List<Vehicle> vehicles = vehicleRepository.findByCustomer_CustomerId(customerId);

        List<CustomerVehiclesResponse.VehicleInfo> vehicleInfos = vehicleMapper.toVehicleInfoList(vehicles);

        for (int i = 0; i < vehicles.size(); i++) {
            Vehicle vehicle = vehicles.get(i);
            CustomerVehiclesResponse.VehicleInfo info = vehicleInfos.get(i);

            odometerRepo.findLatestByVehicleId(vehicle.getVehicleId())
                .ifPresent(r -> info.setLastOdometerReading(r.getReading()));

        }

        CustomerVehiclesResponse response = new CustomerVehiclesResponse();
        response.setCustomerId(customerId);
        response.setVehicles(vehicleInfos);

        log.info("Found {} vehicles for customer: {}", vehicleInfos.size(), customerId);
        return response;
    }

    /**
     * Complete check-in in single page form (all-in-one).
     */
    @Transactional
    public ServiceTicketResponse completeCheckInAll(CompleteCheckInAllRequest request) {
        log.info("Starting single-page check-in for booking: {}", request.getBookingId());

        if (request.getStaffId() == null) {
            throw new CheckInException("Thiếu thông tin nhân viên thực hiện check-in");
        }

        // 1. Validate and get vehicle (tuỳ chọn — có thể tiếp nhận trước, bổ sung xe sau)
        Vehicle vehicle = null;
        if (request.getVehicleId() != null) {
            vehicle = vehicleRepository.findById(request.getVehicleId())
                .orElseThrow(() -> new CheckInException("Không tìm thấy xe với ID: " + request.getVehicleId()));
            log.info("Using vehicle: vehicleId={}, licensePlate={}", vehicle.getVehicleId(), vehicle.getLicensePlate());
        } else {
            log.info("Check-in không kèm xe — sẽ bổ sung sau ở màn chi tiết phiếu");
        }

        // 2. Create Service Ticket
        Integer vehicleIdForTicket = (vehicle != null) ? vehicle.getVehicleId() : null;
        ServiceTicket serviceTicket = serviceTicketService.createServiceTicket(
            request.getBookingId(), vehicleIdForTicket, request.getCustomerId(), request.getStaffId());
        log.info("Created service ticket: ticketCode={}", serviceTicket.getTicketCode());

        ServiceTicket ticketDomain = serviceTicketRepo.findByTicketCode(serviceTicket.getTicketCode())
            .orElseThrow(() -> new CheckInException("Không tìm thấy service ticket vừa tạo"));
        final Integer createdTicketId = ticketDomain.getServiceTicketId();

        if (request.getAdvisorId() == null) {
            throw new CheckInException("Thiếu phân công tư vấn viên.");
        }
        // 3. Upload license plate photo (optional)
        if (request.getLicensePlatePhoto() != null && !request.getLicensePlatePhoto().isEmpty()) {
            try {
                String photoUrl = imageUploadService.uploadImage(request.getLicensePlatePhoto(), FileUploadConstants.FOLDER_VEHICLE);
                VehicleConditionPhoto photo = new VehicleConditionPhoto();
                photo.setServiceTicketId(createdTicketId);
                photo.setCategory(PhotoCategory.LICENSE_PLATE);
                photo.setPhotoUrl(photoUrl);
                photo.setDescription("Ảnh biển số xe");
                photo.setUploadedAt(LocalDateTime.now());
                photo.setUploadedBy(request.getStaffId());
                photoRepo.save(photo);
                log.info("Uploaded license plate photo: {}", photoUrl);
            } catch (IOException e) {
                log.error("Failed to upload license plate photo", e);
                throw new CheckInException("Không thể upload ảnh biển số: " + e.getMessage());
            }
        }

        // 4. Upload vehicle condition photos
        int photoCount = 0;
        try {
            photoCount += savePhotoIfPresent(request.getPhotoFront(), PhotoCategory.FRONT, request.getPhotoFrontDescription(), createdTicketId, request.getStaffId());
            photoCount += savePhotoIfPresent(request.getPhotoRear(), PhotoCategory.BACK, request.getPhotoRearDescription(), createdTicketId, request.getStaffId());
            photoCount += savePhotoIfPresent(request.getPhotoLeftSide(), PhotoCategory.LEFT, request.getPhotoLeftSideDescription(), createdTicketId, request.getStaffId());
            photoCount += savePhotoIfPresent(request.getPhotoRightSide(), PhotoCategory.RIGHT, request.getPhotoRightSideDescription(), createdTicketId, request.getStaffId());
            photoCount += savePhotoIfPresent(request.getPhotoInterior(), PhotoCategory.OVERALL, request.getPhotoInteriorDescription(), createdTicketId, request.getStaffId());
            photoCount += savePhotoIfPresent(request.getPhotoDamage(), PhotoCategory.DAMAGE, request.getPhotoDamageDescription(), createdTicketId, request.getStaffId());
        } catch (IOException e) {
            log.error("Failed to upload vehicle condition photo", e);
            throw new CheckInException("Không thể upload ảnh xe: " + e.getMessage());
        }

//        if (photoCount == 0) {
//            throw new CheckInException("Phải upload ít nhất 1 ảnh tình trạng xe");
//        }
        log.info("Uploaded {} vehicle condition photos", photoCount);

        // 5. Save odometer reading (optional)
        boolean rollbackDetected = false;
        Integer previousReadingValue = null;

        if (request.getOdometerReading() != null && vehicle == null) {
            log.warn("Bỏ qua số km khi check-in vì phiếu chưa gắn xe: bookingId={}", request.getBookingId());
        }
        if (request.getOdometerReading() != null && vehicle != null) {
            Optional<OdometerReading> previousReading = odometerRepo.findLatestByVehicleId(vehicle.getVehicleId());
            if (previousReading.isPresent()) {
                previousReadingValue = previousReading.get().getReading();
                if (request.getOdometerReading() < previousReadingValue) {
                    rollbackDetected = true;
                    log.warn("Odometer rollback detected: vehicleId={}, previous={}, current={}",
                        vehicle.getVehicleId(), previousReadingValue, request.getOdometerReading());
                }
            }

            OdometerReading reading = new OdometerReading();
            reading.setVehicleId(vehicle.getVehicleId());
            reading.setServiceTicketId(createdTicketId);
            reading.setReading(request.getOdometerReading());
            reading.setRecordedAt(LocalDateTime.now());
            reading.setRecordedBy(request.getStaffId());
            reading.setRollbackDetected(rollbackDetected);
            reading.setPreviousReading(previousReadingValue);
            odometerRepo.save(reading);

            log.info("Saved odometer reading: {} km, rollbackDetected={}", request.getOdometerReading(), rollbackDetected);
        }
        //11. set queue
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startOfToday = now.toLocalDate().atStartOfDay();
        LocalDateTime endOfToday = now.toLocalDate().atTime(DayBounds.END_OF_DAY);

        Integer currentMaxQueue = serviceTicketRepo.findMaxQueueNumberForToday(startOfToday, endOfToday);
        int nextQueueNumber = (currentMaxQueue == null) ? 1 : (currentMaxQueue + 1);

        // 6. Update Service Ticket to CREATED
        ticketDomain.setTicketStatus(TicketStatus.CREATED);
        ticketDomain.setCheckInNotes(request.getCheckInNotes());
        ticketDomain.setReceivedAt(LocalDateTime.now());
        ticketDomain.setUpdatedAt(LocalDateTime.now());
        ticketDomain.setQueueNumber(nextQueueNumber);
        ServiceTicket savedTicketAll = serviceTicketRepo.save(ticketDomain);
        log.info("Updated ticket status to DRAFT: {}", savedTicketAll.getTicketCode());

        // 7. Update booking status to DONE
        Booking booking = bookingService.findById(request.getBookingId());
        booking.setStatus(BookingStatus.DONE);
        bookingRepository.save(booking);
        log.info("Updated booking status to DONE: bookingId={}", request.getBookingId());

        // 8. Handle safety inspection choice
        boolean safetyEnabled = request.getSafetyInspection() != null && request.getSafetyInspection();
        if (safetyEnabled) {
            safetyInspectionService.enableInspectionByCode(savedTicketAll.getTicketCode(), request.getStaffId());
            log.info("Safety inspection enabled for ticket: {}", savedTicketAll.getTicketCode());
        } else {
            safetyInspectionService.skipInspectionByCode(savedTicketAll.getTicketCode());
            log.info("Safety inspection skipped for ticket: {}", savedTicketAll.getTicketCode());
        }

        // 9. Assign advisor (bắt buộc — lễ tân phân công khi check-in)
        AssignStaffDto advisorDto = new AssignStaffDto();
        advisorDto.setStaffId(request.getAdvisorId());
        advisorDto.setRoleInTicket("ADVISOR");
        advisorDto.setIsPrimary(true);
        ticketAssignmentService.assignStaff(savedTicketAll.getServiceTicketId(), advisorDto);
        log.info("Advisor {} assigned to ticket {}", request.getAdvisorId(), savedTicketAll.getTicketCode());

        // 9b. Assign technician (tuỳ chọn — lễ tân có thể phân công sớm ngay khi
        // check-in; bỏ trống thì cố vấn dịch vụ phân công sau).
        //
        // Phân công sớm này là "best-effort": nếu người được chọn sẵn từ lúc tạo
        // lịch không còn giữ vai trò kỹ thuật viên (đổi vai trò, nghỉ việc, lịch
        // cũ gán nhầm...) thì KHÔNG được làm hỏng cả lượt check-in — chỉ bỏ qua
        // và cảnh báo, cố vấn dịch vụ sẽ phân công lại sau. Phải kiểm tra role
        // TRƯỚC khi gọi assignStaff vì exception ném ra từ trong assignStaff
        // (cùng transaction) sẽ đánh dấu rollback-only cho cả giao dịch.
        String earlyTechnicianSkipReason = null;
        if (request.getTechnicianId() != null) {
            if (ticketAssignmentService.staffHasRoleForTicket(request.getTechnicianId(), "TECHNICIAN")) {
                AssignStaffDto technicianDto = new AssignStaffDto();
                technicianDto.setStaffId(request.getTechnicianId());
                technicianDto.setRoleInTicket("TECHNICIAN");
                technicianDto.setIsPrimary(true);
                ticketAssignmentService.assignStaff(savedTicketAll.getServiceTicketId(), technicianDto);
                log.info("Technician {} assigned to ticket {}", request.getTechnicianId(), savedTicketAll.getTicketCode());
            } else {
                earlyTechnicianSkipReason = "Kỹ thuật viên phân công sẵn (#" + request.getTechnicianId()
                    + ") không còn giữ vai trò kỹ thuật viên — đã bỏ qua, cố vấn dịch vụ sẽ phân công lại.";
                log.warn("Bỏ qua phân công kỹ thuật viên sớm cho phiếu {}: staffId={} không có role TECHNICIAN",
                    savedTicketAll.getTicketCode(), request.getTechnicianId());
            }
        }

        // 9. Build warnings
        List<ServiceTicketResponse.Warning> warnings = new ArrayList<>();

        if (rollbackDetected) {
            ServiceTicketResponse.Warning w = new ServiceTicketResponse.Warning();
            w.setCode("ODOMETER_ROLLBACK");
            w.setMessage(String.format(
                "CẢNH BÁO: Số công tơ mét hiện tại (%d km) nhỏ hơn lần trước (%d km). Có thể đã bị lùi công tơ mét.",
                request.getOdometerReading(), previousReadingValue));
            w.setSeverity("WARNING");
            warnings.add(w);
        }
        warnings.addAll(buildAppointmentWarnings(booking));

        if (earlyTechnicianSkipReason != null) {
            ServiceTicketResponse.Warning w = new ServiceTicketResponse.Warning();
            w.setCode("EARLY_TECHNICIAN_SKIPPED");
            w.setMessage(earlyTechnicianSkipReason);
            w.setSeverity("INFO");
            warnings.add(w);
        }

        // 10. Build response
        ServiceTicketResponse response = serviceTicketDtoMapper.toResponse(savedTicketAll);
        Estimate latestEstimate = estimateInternalApi.findLatestByServiceTicketId(savedTicketAll.getServiceTicketId());
        if (latestEstimate != null) {
            response.setEstimateId(latestEstimate.getId());
        }

        List<VehicleConditionPhoto> photos = photoRepo.findByServiceTicketId(savedTicketAll.getServiceTicketId());
        response.setPhotos(photoResponseMapper.toPhotoInfoList(photos));
        response.setWarnings(warnings);
        response.setSafetyInspectionEnabled(safetyEnabled);
        response.setCustomerId(request.getCustomerId());
        response.setAdvisorId(request.getAdvisorId());

        if (safetyEnabled) {
            response.setInspectionStatus(InspectionStatus.PENDING);
        } else {
            response.setInspectionStatus(InspectionStatus.SKIPPED);
        }

        log.info("Single-page check-in completed successfully: ticketCode={}, photoCount={}, warnings={}",
            savedTicketAll.getTicketCode(), photoCount, warnings.size());
        //
        String customerInfo = "";
        if (request.getCustomerId() != null) {
            var customerOpt = customerRepository.findById(request.getCustomerId());
            if (customerOpt.isPresent()) {
                var c = customerOpt.get();
                customerInfo = " - KH: " + c.getFullName() + " (" + c.getPhone() + ")";
            }
        }
        staffNotifyService.createNotificationAssignAuto(
            response.getAdvisorId(),
            "Đã được giao phiếu: " + savedTicketAll.getTicketCode() + customerInfo,
            "Đã được giao phiếu: " + savedTicketAll.getTicketCode() + customerInfo + "; Vui lòng mở trang Điều phối dịch vụ để xác nhận!",
            savedTicketAll.getCreatedBy(),
            "http://localhost:5173/advisor/inspection"
        );
        return response;
    }

    // === Private helpers ===

    private int savePhotoIfPresent(
            org.springframework.web.multipart.MultipartFile file,
            PhotoCategory category,
            String description,
            Integer ticketId,
            Integer staffId) throws IOException {
        if (file == null || file.isEmpty()) return 0;
        String url = imageUploadService.uploadImage(file, FileUploadConstants.FOLDER_VEHICLE);
        VehicleConditionPhoto photo = new VehicleConditionPhoto();
        photo.setServiceTicketId(ticketId);
        photo.setCategory(category);
        photo.setPhotoUrl(url);
        photo.setDescription(description);
        photo.setUploadedAt(LocalDateTime.now());
        photo.setUploadedBy(staffId);
        photoRepo.save(photo);
        log.info("Uploaded photo: category={}, url={}", category, url);
        return 1;
    }

    private List<ServiceTicketResponse.Warning> buildAppointmentWarnings(Booking booking) {
        List<ServiceTicketResponse.Warning> warnings = new ArrayList<>();
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();

        if (!booking.getScheduledDate().equals(today)) {
            ServiceTicketResponse.Warning w = new ServiceTicketResponse.Warning();
            w.setCode("APPOINTMENT_DATE_MISMATCH");
            w.setMessage(String.format("Khách hàng đến sai ngày hẹn. Ngày hẹn: %s, Ngày đến: %s",
                booking.getScheduledDate(), today));
            w.setSeverity("WARNING");
            warnings.add(w);
        }

        LocalTime scheduledTime = booking.getScheduledTime();
        int minutesDiff = Math.abs(now.toSecondOfDay() - scheduledTime.toSecondOfDay()) / 60;
        if (minutesDiff > 30) {
            ServiceTicketResponse.Warning w = new ServiceTicketResponse.Warning();
            w.setCode("APPOINTMENT_TIME_MISMATCH");
            w.setMessage(String.format("Khách hàng đến sai giờ hẹn. Giờ hẹn: %s, Giờ đến: %s",
                scheduledTime, now));
            w.setSeverity("INFO");
            warnings.add(w);
        }

        return warnings;
    }
}
