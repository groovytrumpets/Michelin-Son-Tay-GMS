package com.g42.platform.gms.warehouse.api.dto.request;

import com.g42.platform.gms.common.enums.WarehouseTypeEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateWarehouseRequest {

    @NotBlank(message = "Mã kho không được để trống")
    @Size(max = 20, message = "Mã kho tối đa 20 ký tự")
    private String warehouseCode;

    @NotBlank(message = "Tên kho không được để trống")
    @Size(max = 100, message = "Tên kho tối đa 100 ký tự")
    private String warehouseName;

    @NotNull(message = "Loại kho không được để trống")
    private WarehouseTypeEnum warehouseType;

    /** ID kho cha — bắt buộc khi warehouseType = BRANCH hoặc DEFECTIVE; kho cha được là bất kỳ kho nào không phải kho lỗi (kho đa cấp) */
    private Integer parentWarehouseId;

    private String address;

    private Integer managerStaffId;

    /** Ký hiệu kho trên số phiếu (VD MCL). Bỏ trống = lấy theo mã kho. */
    @Size(max = 12, message = "Ký hiệu trên số phiếu tối đa 12 ký tự")
    private String docPrefix;
}
