package com.g42.platform.gms.service_ticket_management.api.dto.manage;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Một ảnh/video gắn với phiếu dịch vụ: chứng từ thanh toán hoặc ảnh xe lúc tiếp nhận. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketPhotoDto {
    public static final String SOURCE_PROOF = "PROOF";
    public static final String SOURCE_CHECK_IN = "CHECK_IN";

    private Integer serviceTicketId;
    /** PROOF = chứng từ thanh toán, CHECK_IN = ảnh xe lúc tiếp nhận. */
    private String source;
    /** IMAGE hoặc VIDEO. */
    private String mediaType;
    private String url;
    /** Nhãn ngắn hiện khi rê chuột: tên file chứng từ, hoặc góc chụp (+ mô tả hư hỏng). */
    private String label;
}
