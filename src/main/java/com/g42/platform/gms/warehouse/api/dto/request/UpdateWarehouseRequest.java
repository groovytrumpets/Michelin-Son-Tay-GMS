package com.g42.platform.gms.warehouse.api.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateWarehouseRequest {

    @Size(max = 100, message = "Tên kho tối đa 100 ký tự")
    private String warehouseName;

    private String address;

    private Integer managerStaffId;

    /** true = bỏ gán quản lý kho (managerStaffId null nghĩa là giữ nguyên nên cần cờ riêng). */
    private Boolean clearManager;

    /**
     * Đổi kho cha (null = giữ nguyên). Không được chọn chính nó hoặc kho con cháu của nó,
     * không được chọn kho lỗi; kho tổng (MASTER) luôn là gốc nên không có kho cha.
     */
    private Integer parentWarehouseId;

    /**
     * Ký hiệu kho trên số phiếu nhập/xuất (VD MCL → NK-MCL-0001). null = giữ nguyên,
     * chuỗi rỗng = bỏ ký hiệu riêng (quay về lấy theo mã kho). Chỉ ảnh hưởng phiếu tạo SAU khi đổi.
     */
    @Size(max = 12, message = "Ký hiệu trên số phiếu tối đa 12 ký tự")
    private String docPrefix;
}
