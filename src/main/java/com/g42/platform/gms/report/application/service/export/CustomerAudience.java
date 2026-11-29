package com.g42.platform.gms.report.application.service.export;

import java.util.Locale;

/**
 * Đối tượng khách để tách báo cáo tổng hợp: đại lý / garage (mua sỉ linh kiện) hay khách lẻ.
 * Khách chốt chia đúng hai nhóm này (2026-11-29).
 *
 * <p>Xếp vào {@link #DEALER} khi {@code customer_type} là DEALER / GARAGE <b>hoặc</b> cờ
 * {@code is_dealer} bật. Phải xét cả cờ vì đại lý tự bấm chuyển vai trò ở cổng khách hàng
 * ({@code CustomerProfileService.switchRole}) làm {@code customer_type} nhảy qua lại DEALER ↔ INDIVIDUAL,
 * còn {@code is_dealer} thì giữ nguyên. Khách vãng lai, phiếu không gắn hồ sơ và mọi loại còn lại là
 * {@link #RETAIL}.
 */
public enum CustomerAudience {
    DEALER("Đại lý / Garage"),
    RETAIL("Khách lẻ");

    private final String label;

    CustomerAudience(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static CustomerAudience of(String customerType, boolean isDealer) {
        if (isDealer) return DEALER;
        String type = customerType == null ? "" : customerType.trim().toUpperCase(Locale.ROOT);
        return "DEALER".equals(type) || "GARAGE".equals(type) ? DEALER : RETAIL;
    }

    /** Mã từ request: DEALER | RETAIL; còn lại (null, rỗng, ALL) = không lọc. */
    public static CustomerAudience parseFilter(String code) {
        if (code == null) return null;
        String value = code.trim().toUpperCase(Locale.ROOT);
        return switch (value) {
            case "DEALER" -> DEALER;
            case "RETAIL" -> RETAIL;
            default -> null;
        };
    }
}
