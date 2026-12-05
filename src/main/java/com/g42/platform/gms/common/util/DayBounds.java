package com.g42.platform.gms.common.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Mốc cuối ngày dùng cho truy vấn {@code BETWEEN} trên cột DATETIME của MySQL.
 *
 * <p>ĐỪNG dùng {@code LocalTime.MAX} (23:59:59.999999999): MySQL chỉ giữ 6 chữ số phần
 * giây nên làm tròn tham số đó LÊN thành 00:00:00 của ngày hôm sau — lọc ngày 30/11 vẫn
 * ra các dòng 01/12 00:00 (lượt sổ cũ, phiếu nhập bù không ghi giờ). Đã thử trên
 * MySQL 9 + Connector/J 9.5.
 */
public final class DayBounds {

    /** 23:59:59.999999 — chính xác tới micro giây, MySQL không làm tròn sang ngày sau. */
    public static final LocalTime END_OF_DAY = LocalTime.of(23, 59, 59, 999_999_000);

    private DayBounds() {
    }

    public static LocalDateTime endOfDay(LocalDate date) {
        return date.atTime(END_OF_DAY);
    }
}
