package com.g42.platform.gms.vehicle.service;

import lombok.Getter;

import java.util.Map;

/**
 * Đổi biển số của một xe thành biển số mà CHÍNH chủ xe đó đã có ở một dòng xe khác.
 *
 * <p>Hai dòng xe cùng biển của cùng một khách là nhập trùng, nên không được để song song —
 * nhưng trường hợp hay gặp là cùng một chiếc xe bị tách thành hai dòng (gõ sai biển ở một
 * phiếu), và người dùng sửa biển chính là để "nhập" chúng lại. Thay vì chặn cứng, trả lỗi
 * này kèm thông tin hai xe để màn hình hỏi "Gộp 2 xe thành 1?", rồi gửi lại kèm id xe đích
 * là gộp (chuyển toàn bộ phiếu/lịch sử sang xe đích, xoá dòng xe đang sửa).
 *
 * <p>{@code data} gồm: vehicleId, licensePlate (xe đang sửa), existingVehicleId, existingPlate,
 * existingBrand, existingModel, usages (danh sách "2 phiếu dịch vụ"... của xe đang sửa).
 */
@Getter
public class SameOwnerPlateException extends RuntimeException {

    public static final String CODE = "VEHICLE_PLATE_SAME_OWNER";

    private final transient Map<String, Object> data;

    public SameOwnerPlateException(String message, Map<String, Object> data) {
        super(message);
        this.data = data;
    }
}
