package com.g42.platform.gms.service_ticket_management.api.dto.checkin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * Request DTO for looking up booking by booking code.
 * Used in check-in flow to retrieve booking information.
 */
@Data
public class BookingLookupRequest {
    
    /**
     * Chỉ chặn ký tự lạ, KHÔNG ép theo một mẫu mã cụ thể: mã lịch hẹn đã đổi từ MST_XXXXXX sang
     * &lt;mã xưởng&gt;-SX-0001 (12/12/2026) và mẫu cũ ở đây đã làm mọi lịch mới không check-in được.
     * Mã không tồn tại thì lookup tự báo "Không tìm thấy booking".
     */
    @NotBlank(message = "Mã booking là bắt buộc")
    @Pattern(regexp = "^[A-Za-z0-9_-]{3,40}$",
             message = "Mã lịch hẹn không hợp lệ (chỉ gồm chữ, số, dấu - hoặc _)")
    private String bookingCode;
}
