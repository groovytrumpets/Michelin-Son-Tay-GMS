package com.g42.platform.gms.booking_management.domain.entity;

import com.g42.platform.gms.auth.entity.CustomerProfile;
import com.g42.platform.gms.booking_management.domain.enums.BookingEnum;
import com.g42.platform.gms.vehicle.entity.Vehicle;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Booking {

    private Integer bookingId;
    private String bookingCode;
    private Integer customerId;
    private LocalDate scheduledDate;
    private LocalTime scheduledTime;
    private BookingEnum status;
    private String description;
    private Boolean isGuest = false;
    private LocalDateTime createdAt;
    private List<CatalogItem> services;
    private Integer queueOrder;
    private Integer estimateTime;
    /**
     * Báo giá gắn với lịch. PHẢI có ở đây dù màn quản lý lịch không dùng: mọi lần lưu
     * đi qua domain → BookingJpa, field nào thiếu ở domain sẽ bị ghi đè thành NULL.
     * Trước đây thiếu field này nên tự đánh "Không đến"/xếp hàng/đổi chỗ làm lịch mất
     * liên kết báo giá, hàng giữ cho lịch thành mồ côi (job quét đêm không tìm ra lịch).
     */
    private Integer estimateId;
    /** Cùng lý do với estimateId: thiếu thì mỗi lần lưu cột is_parts_sale bị đặt về false. */
    private Boolean isPartsSale = false;
    /** Xưởng nhận lịch (Liquibase 044). */
    private Integer branchId;

}