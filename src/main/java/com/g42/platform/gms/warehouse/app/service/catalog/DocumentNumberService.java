package com.g42.platform.gms.warehouse.app.service.catalog;

import com.g42.platform.gms.warehouse.domain.entity.Warehouse;
import com.g42.platform.gms.warehouse.domain.repository.WarehouseRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Số phiếu nhập / xuất kho theo số thứ tự, đầu số cho biết loại phiếu và kho:
 * {@code NK-MCL-0001}, {@code XK-MCL-0001}...
 *
 * <p>Bộ đếm nằm ở bảng {@code document_sequence} (changeset 060), tăng trong CÙNG giao dịch
 * tạo phiếu: khoá dòng giữ tới lúc commit nên hai người tạo cùng lúc không trùng số, còn
 * phiếu bị rollback thì số cũng trả lại.
 */
@Service
@RequiredArgsConstructor
public class DocumentNumberService {

    public static final String TYPE_STOCK_ENTRY = "NK";
    public static final String TYPE_STOCK_ISSUE = "XK";

    /** Ký hiệu tối đa — cột mã phiếu chỉ VARCHAR(30): "NK-" + 12 + "-" + số. */
    public static final int MAX_PREFIX_LENGTH = 12;
    private static final String FALLBACK_PREFIX = "KHO";

    private final JdbcTemplate jdbcTemplate;
    private final WarehouseRepo warehouseRepo;

    /**
     * Cấp số tiếp theo cho loại phiếu {@code type} tại kho {@code warehouseId}.
     *
     * @param taken kiểm tra mã đã có phiếu dùng chưa (phòng ai đó đã gõ tay đúng mã đó) — trùng thì lấy số kế
     */
    @Transactional
    public String next(String type, Integer warehouseId, Predicate<String> taken) {
        String prefix = warehouseId == null ? FALLBACK_PREFIX
                : warehouseRepo.findById(warehouseId).map(DocumentNumberService::effectivePrefix).orElse(FALLBACK_PREFIX);
        String key = type + "-" + prefix;
        String code;
        do {
            code = String.format("%s-%04d", key, nextValue(key));
        } while (taken != null && taken.test(code));
        return code;
    }

    // LAST_VALUE là từ khoá dành riêng của MySQL 8 (hàm cửa sổ) → tên cột PHẢI bọc `...`,
    // không thì mọi lần cấp số đều lỗi cú pháp SQL (phiếu nhập/xuất, thu tiền bán hàng, duyệt nhập bù → 500).
    private long nextValue(String key) {
        jdbcTemplate.update(
                "INSERT INTO document_sequence (seq_key, `last_value`, updated_at) VALUES (?, 1, NOW()) "
                        + "ON DUPLICATE KEY UPDATE `last_value` = `last_value` + 1, updated_at = NOW()",
                key);
        Long value = jdbcTemplate.queryForObject(
                "SELECT `last_value` FROM document_sequence WHERE seq_key = ?", Long.class, key);
        return value == null ? 1L : value;
    }

    /** Ký hiệu đang dùng của kho: ký hiệu riêng nếu đã đặt, không thì mã kho bỏ dấu/khoảng trắng. */
    public static String effectivePrefix(Warehouse warehouse) {
        if (warehouse == null) return FALLBACK_PREFIX;
        String own = sanitizePrefix(warehouse.getDocPrefix());
        if (own != null) return own;
        String fromCode = sanitizePrefix(warehouse.getWarehouseCode());
        return fromCode != null ? fromCode : FALLBACK_PREFIX + warehouse.getWarehouseId();
    }

    /**
     * Chuẩn hoá ký hiệu: bỏ dấu tiếng Việt, viết hoa, chỉ giữ chữ + số, cắt còn
     * {@value #MAX_PREFIX_LENGTH} ký tự. Rỗng sau khi chuẩn hoá thì trả null.
     */
    public static String sanitizePrefix(String raw) {
        if (raw == null) return null;
        String noMarks = Normalizer.normalize(raw.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        String cleaned = noMarks.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (cleaned.isEmpty()) return null;
        return cleaned.length() > MAX_PREFIX_LENGTH ? cleaned.substring(0, MAX_PREFIX_LENGTH) : cleaned;
    }
}
