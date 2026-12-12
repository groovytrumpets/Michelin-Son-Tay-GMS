package com.g42.platform.gms.common.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bộ đếm số thứ tự chứng từ dùng chung, lưu ở bảng {@code document_sequence} (changeset 060).
 *
 * <p>Tăng bằng {@code INSERT ... ON DUPLICATE KEY UPDATE} trong CÙNG giao dịch tạo chứng từ: khoá
 * dòng giữ tới lúc commit nên hai người tạo cùng lúc không bao giờ nhận cùng số, còn chứng từ bị
 * rollback thì số cũng được trả lại (không nhảy số). Khởi động lại backend không làm đếm lại.
 *
 * <p>Khoá ({@code seq_key}, tối đa 40 ký tự) do bên gọi tự đặt và phải không trùng giữa các loại
 * chứng từ — VD phiếu kho dùng "NK-MCL", phiếu sửa xe / bán hàng dùng "PHIEU:ST-SX".
 */
@Component
@RequiredArgsConstructor
public class DocumentSequenceCounter {

    private final JdbcTemplate jdbcTemplate;

    // LAST_VALUE là từ khoá dành riêng của MySQL 8 (hàm cửa sổ) → tên cột PHẢI bọc `...`,
    // không thì mọi lần cấp số đều lỗi cú pháp SQL (đã gây 500 trên production 08/12/2026).
    @Transactional
    public long next(String key) {
        jdbcTemplate.update(
                "INSERT INTO document_sequence (seq_key, `last_value`, updated_at) VALUES (?, 1, NOW()) "
                        + "ON DUPLICATE KEY UPDATE `last_value` = `last_value` + 1, updated_at = NOW()",
                key);
        Long value = jdbcTemplate.queryForObject(
                "SELECT `last_value` FROM document_sequence WHERE seq_key = ?", Long.class, key);
        return value == null ? 1L : value;
    }
}
