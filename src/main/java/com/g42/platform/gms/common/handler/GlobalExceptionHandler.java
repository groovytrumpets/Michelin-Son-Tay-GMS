package com.g42.platform.gms.common.handler;

import com.g42.platform.gms.aiassistant.exception.AiAssistantException;
import com.g42.platform.gms.analytics.exception.GoogleAnalyticsException;
import com.g42.platform.gms.attendancerequest.domain.exception.AttendanceRequestException;
import com.g42.platform.gms.auth.constant.AuthErrorCode;
import com.g42.platform.gms.billing.domain.exception.BillingException;
import com.g42.platform.gms.chat.exception.ChatException;
import com.g42.platform.gms.booking.customer.domain.exception.BookingException;
import com.g42.platform.gms.booking_management.domain.exception.BookingStaffException;
import com.g42.platform.gms.bugreport.exception.BugReportException;
import com.g42.platform.gms.common.dto.ApiResponse;
import com.g42.platform.gms.common.dto.ApiResponses;
import com.g42.platform.gms.auth.exception.AuthException;
import com.g42.platform.gms.customer.domain.exception.CustomerException;
import com.g42.platform.gms.estimation.domain.exception.EstimateException;
import com.g42.platform.gms.manager.attendance.domain.exception.AttendanceException;
import com.g42.platform.gms.manager.schedule.domain.exception.ScheduleException;
import com.g42.platform.gms.marketing.service_catalog.domain.exception.ServiceException;
import com.g42.platform.gms.marketing.service_combo.domain.exception.ComboItemException;
import com.g42.platform.gms.service_ticket_management.domain.exception.AssignmentException;
import com.g42.platform.gms.service_ticket_management.domain.exception.CheckInException;
import com.g42.platform.gms.promotion.domain.exception.PromotionException;
import com.g42.platform.gms.staff.attendance.domain.exception.StaffAttendanceException;
import com.g42.platform.gms.staff.profile.domain.exception.StaffException;
import com.g42.platform.gms.warehouse.domain.exception.WarehouseException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Arrays;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AuthException.class)
    public ResponseEntity<ApiResponse<?>> handleAuthException(AuthException ex) {
        System.err.println("Auth Error: " + ex.getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler(BugReportException.class)
    public ResponseEntity<ApiResponse<?>> handleBugReportException(BugReportException ex) {
        System.err.println("Bug Report Error: " + ex.getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ApiResponses.error(ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler(BookingException.class)
    public ResponseEntity<ApiResponse<?>> handleBookingException(BookingException ex) {
        System.err.println("Booking Error: " + ex.getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode(), ex.getMessage()));
    }

    /**
     * Xử lý lỗi Validation (@NotNull, @Size...)
     */
    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<?>> handleValidationException(
            org.springframework.web.bind.MethodArgumentNotValidException ex
    ) {
        String message = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .findFirst()
                .map(err -> err.getDefaultMessage()) // Chỉ lấy message lỗi
                .orElse("Dữ liệu không hợp lệ");

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(AuthErrorCode.VALIDATION_ERROR.name(), message));
    }

    /**
     * Giữ nguyên mã trạng thái mà code đã cố ý chọn khi ném ResponseStatusException.
     *
     * Không có handler này thì mọi ResponseStatusException rơi xuống handleException(Exception)
     * và bị biến thành 500 SYSTEM_ERROR — sai hoàn toàn với ý của chỗ ném ra. Hậu quả thật đã
     * gặp: mặt hàng chưa có bài viết thì GET /api/public/item-posts/by-catalog-item/{id} trả 404
     * "Không tìm thấy bài viết" (chuyện bình thường), nhưng FE lại nhận 500 nên ServerDownOverlay
     * bật lên báo "mất kết nối với máy chủ", kèm một stack trace vô nghĩa trong log.
     *
     * 4xx là câu trả lời nghiệp vụ, log một dòng WARN gọn là đủ; chỉ 5xx mới cần stack trace.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<?>> handleResponseStatus(
            ResponseStatusException ex, jakarta.servlet.http.HttpServletRequest request) {
        HttpStatusCode status = ex.getStatusCode();
        String reason = ex.getReason() != null && !ex.getReason().isBlank()
                ? ex.getReason()
                : "Yêu cầu không hợp lệ.";

        if (status.is5xxServerError()) {
            log.error("Lỗi máy chủ ở {} {}", request.getMethod(), request.getRequestURI(), ex);
        } else {
            log.warn("{} ở {} {}: {}", status.value(), request.getMethod(), request.getRequestURI(), reason);
        }

        return ResponseEntity.status(status).body(ApiResponses.error(codeFor(status), reason));
    }

    /**
     * Lỗi nghiệp vụ của tiếp nhận / phiếu dịch vụ. Trước đây không có handler nên mọi
     * CheckInException ("Xe đã gắn với phiếu nên không thể để trống biển số"...) đều bị biến
     * thành 500 "Lỗi hệ thống" — người dùng không biết mình nhập sai ô nào.
     * Lỗi gắn với một ô nhập thì trả kèm data.field để FE hiện ngay dưới ô đó.
     */
    @ExceptionHandler(CheckInException.class)
    public ResponseEntity<ApiResponse<?>> handleCheckInException(
            CheckInException ex, jakarta.servlet.http.HttpServletRequest request) {
        log.warn("400 ở {} {}: {} - {}", request.getMethod(), request.getRequestURI(), ex.getCode(), ex.getMessage());
        Object data = ex.getField() == null ? null : java.util.Map.of("field", ex.getField());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode(), ex.getMessage(), data));
    }

    /**
     * Đổi biển số thành biển mà chính khách đó đã có ở xe khác: chưa phải lỗi — FE hỏi "gộp 2
     * xe thành 1?" rồi gửi lại kèm id xe đích. 409 + data mô tả hai xe.
     */
    @ExceptionHandler(com.g42.platform.gms.vehicle.service.SameOwnerPlateException.class)
    public ResponseEntity<ApiResponse<?>> handleSameOwnerPlate(
            com.g42.platform.gms.vehicle.service.SameOwnerPlateException ex,
            jakarta.servlet.http.HttpServletRequest request) {
        log.info("409 ở {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ApiResponses.error(com.g42.platform.gms.vehicle.service.SameOwnerPlateException.CODE,
                        ex.getMessage(), ex.getData()));
    }

    /**
     * Body JSON hỏng hoặc sai kiểu (số quá lớn cho Integer, ngày giờ sai định dạng...) là lỗi
     * phía client — trả 400 thay vì để rơi xuống 500 "Lỗi hệ thống".
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<?>> handleNotReadable(
            HttpMessageNotReadableException ex, jakarta.servlet.http.HttpServletRequest request) {
        log.warn("400 ở {} {}: body không đọc được - {}", request.getMethod(), request.getRequestURI(),
                ex.getMostSpecificCause().getMessage());
        String message = "Dữ liệu gửi lên không đúng định dạng. Vui lòng kiểm tra lại các ô đã nhập.";
        Object data = null;
        if (ex.getCause() instanceof com.fasterxml.jackson.databind.JsonMappingException jme
                && !jme.getPath().isEmpty() && jme.getPath().get(0).getFieldName() != null) {
            String field = jme.getPath().get(0).getFieldName();
            message = "Giá trị của ô \"" + field + "\" không đúng định dạng.";
            data = java.util.Map.of("field", field);
        }
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(AuthErrorCode.VALIDATION_ERROR.name(), message, data));
    }

    /** Mã lỗi cho FE đọc: tên của mã trạng thái HTTP, VD 404 → "NOT_FOUND". */
    private static String codeFor(HttpStatusCode status) {
        HttpStatus resolved = HttpStatus.resolve(status.value());
        return resolved != null ? resolved.name() : "HTTP_" + status.value();
    }

    /**
     * Xử lý lỗi hệ thống không mong muốn (NullPointer, DB Connection...)
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<?>> handleException(Exception ex, jakarta.servlet.http.HttpServletRequest request) {
        // Phải log qua SLF4J chứ không dùng printStackTrace(): stack trace in thẳng ra
        // System.err không đi qua Logback nên không lọt vào InMemoryLogAppender, khiến
        // trang /backend-logs chỉ thấy câu SQL mà không bao giờ thấy nguyên nhân lỗi 500.
        log.error("Lỗi không xử lý ở {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponses.error(
                        AuthErrorCode.SYSTEM_ERROR.name(),
                        "Lỗi hệ thống. Vui lòng thử lại sau."
                ));
    }

    @ExceptionHandler(ServiceException.class)
    public ResponseEntity<ApiResponse<?>> handleServiceException(ServiceException ex) {

        System.err.println("Service Catalog Error: " + ex.getCode() + " - " + ex.getMessage());


        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }
    @ExceptionHandler(BookingStaffException.class)
    public ResponseEntity<ApiResponse<?>> handleBookingManagementException(BookingStaffException ex) {

        System.err.println("Booking Management Error: " + ex.getCode() + " - " + ex.getMessage());


        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }
    @ExceptionHandler(StaffAttendanceException.class)
    public ResponseEntity<ApiResponse<?>> handleBookingManagementException(StaffAttendanceException ex) {

        System.err.println("Staff Attendance Error: " + ex.getCode() + " - " + ex.getMessage());


        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }
    @ExceptionHandler(CustomerException.class)
    public ResponseEntity<ApiResponse<?>> handleBookingManagementException(CustomerException ex) {

        System.err.println("Customer Error: " + ex.getCode() + " - " + ex.getMessage());


        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }
    @ExceptionHandler(StaffException.class)
    public ResponseEntity<ApiResponse<?>> handleBookingManagementException(StaffException ex) {

        System.err.println("Customer Error: " + ex.getCode() + " - " + ex.getMessage());


        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }
    @ExceptionHandler(AssignmentException.class)
    public ResponseEntity<ApiResponse<?>> handleBookingManagementException(AssignmentException ex) {

        System.err.println("Staff Assignment Error: " + ex.getCode() + " - " + ex.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }

    @ExceptionHandler(PromotionException.class)
    public ResponseEntity<ApiResponse<?>> handlePromotionException(PromotionException ex) {

        System.err.println("Customer Error: " + ex.getCode() + " - " + ex.getMessage());


        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }

    @ExceptionHandler(AttendanceException.class)
    public ResponseEntity<ApiResponse<?>> handleAttendanceException(AttendanceException ex) {
        System.err.println("Attendance Error: " + ex.getErrorCode().getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getErrorCode().getCode(), ex.getMessage()));
    }

    @ExceptionHandler(AttendanceRequestException.class)
    public ResponseEntity<ApiResponse<?>> handleAttendanceRequestException(AttendanceRequestException ex) {
        System.err.println("Attendance Request Error: " + ex.getErrorCode().getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getErrorCode().getCode(), ex.getMessage()));
    }

    @ExceptionHandler(ScheduleException.class)
    public ResponseEntity<ApiResponse<?>> handleScheduleException(ScheduleException ex) {
        System.err.println("Schedule Error: " + ex.getErrorCode().name() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getErrorCode().name(), ex.getMessage()));
    }
    @ExceptionHandler(WarehouseException.class)
    public ResponseEntity<ApiResponse<?>> handleScheduleException(WarehouseException ex) {
        System.err.println("Warehouse Error: " + ex.getCode().name() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Object>> handleEnumError(
            MethodArgumentTypeMismatchException ex) {

        if (ex.getRequiredType() != null &&
                ex.getRequiredType().isEnum()) {

            String validValues = Arrays.toString(
                    ex.getRequiredType().getEnumConstants()
            );

            return ResponseEntity.badRequest().body(
                    ApiResponses.error("FAIL",
                            "Invalid value for parameter '"
                                    + ex.getName() +
                                    "'. Allowed values: " + validValues
                    )
            );
        }

        return ResponseEntity.badRequest().body(
                ApiResponses.error("FAIL","Invalid request parameter")
        );
    }

    /**
     * Xử lý lỗi IllegalArgumentException (ví dụ: date range validation - ER021)
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<?>> handleIllegalArgumentException(IllegalArgumentException ex) {
        System.err.println("Validation Error: " + ex.getMessage());
        
        // Extract error code if present in message (e.g., "Invalid Date Range (ER021): ...")
        String errorCode = "VALIDATION_ERROR";
        String message = ex.getMessage();
        
        if (message != null && message.contains("ER021")) {
            errorCode = "ER021";
            message = "Invalid Date Range";
        }
        
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(errorCode, message));
    }

    /**
     * Xử lý lỗi AccessDeniedException (ví dụ: non-technician access - ER034)
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<?>> handleAccessDeniedException(AccessDeniedException ex) {
        System.err.println("Access Denied: " + ex.getMessage());
        
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(ApiResponses.error("ER034", "Access Denied"));
    }
    @ExceptionHandler(EstimateException.class)
    public ResponseEntity<ApiResponse<?>> handleBookingException(EstimateException ex) {
        System.err.println("Estimate Exception Error: " + ex.getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getCode().name(), ex.getMessage()));
    }
    @ExceptionHandler(BillingException.class)
    public ResponseEntity<ApiResponse<?>> handleBookingException(BillingException ex) {
        System.err.println("Billing Error: " + ex.getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.errorBill(ex.getCode().name(), ex.getMessage()));
    }
    @ExceptionHandler(ChatException.class)
    public ResponseEntity<ApiResponse<?>> handleChatException(ChatException ex) {
        System.err.println("Chat Error: " + ex.getErrorCode().getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.error(ex.getErrorCode().getCode(), ex.getMessage()));
    }

    @ExceptionHandler(AiAssistantException.class)
    public ResponseEntity<ApiResponse<?>> handleAiAssistantException(AiAssistantException ex) {
        System.err.println("AI Assistant Error: " + ex.getErrorCode().getCode() + " - " + ex.getMessage());
        HttpStatus status = switch (ex.getErrorCode()) {
            case NOT_CONFIGURED -> HttpStatus.SERVICE_UNAVAILABLE;
            case UPSTREAM_ERROR, EMPTY_RESPONSE -> HttpStatus.BAD_GATEWAY;
            case RATE_LIMITED, QUOTA_EXHAUSTED -> HttpStatus.TOO_MANY_REQUESTS;
            case OVERLOADED -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return ResponseEntity
                .status(status)
                .body(ApiResponses.error(ex.getErrorCode().getCode(), ex.getMessage()));
    }

    @ExceptionHandler(GoogleAnalyticsException.class)
    public ResponseEntity<ApiResponse<?>> handleGoogleAnalyticsException(GoogleAnalyticsException ex) {
        System.err.println("Google Analytics Error: " + ex.getErrorCode().getCode() + " - " + ex.getMessage());
        HttpStatus status = switch (ex.getErrorCode()) {
            case NOT_CONFIGURED, PROPERTY_NOT_CONFIGURED, SITE_NOT_CONFIGURED -> HttpStatus.SERVICE_UNAVAILABLE;
            // Cần người vào bấm Kết nối lại — cùng nhóm "chưa kết nối" với NOT_CONNECTED
            case NOT_CONNECTED, RECONNECT_REQUIRED -> HttpStatus.CONFLICT;
            case INVALID_STATE -> HttpStatus.BAD_REQUEST;
            case UPSTREAM_ERROR -> HttpStatus.BAD_GATEWAY;
        };
        return ResponseEntity
                .status(status)
                .body(ApiResponses.error(ex.getErrorCode().getCode(), ex.getMessage()));
    }

    @ExceptionHandler(ComboItemException.class)
    public ResponseEntity<ApiResponse<?>> handleComboException(ComboItemException ex) {
        System.err.println("ComboItem Error: " + ex.getCode() + " - " + ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponses.errorBill(ex.getCode().name(), ex.getMessage()));
    }
}