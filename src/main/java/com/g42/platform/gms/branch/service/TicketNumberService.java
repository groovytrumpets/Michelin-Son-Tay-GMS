package com.g42.platform.gms.branch.service;

import com.g42.platform.gms.common.service.DocumentSequenceCounter;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Mã phiếu sửa xe / bán hàng / nhập bù theo số thứ tự, đầu mã là ký hiệu xưởng:
 * {@code ST-SX-0001} (lịch hẹn → phiếu sửa xe), {@code ST-BH-0001} (phiếu bán hàng),
 * {@code ST-NB-0001} (phiếu nhập bù ngày trước).
 *
 * <p>Ký hiệu xưởng = mã xưởng ở màn Cấu hình xưởng (bỏ dấu, chỉ giữ chữ + số). Mỗi xưởng + loại
 * phiếu có dãy số riêng, chạy liên tục, không đếm lại khi khởi động lại (xem
 * {@link DocumentSequenceCounter}). Phiếu cũ giữ nguyên mã cũ (MST_xxx / BLK_xxx).
 *
 * <p>Phiếu sửa xe lấy luôn mã của lịch hẹn (check-in dùng booking_code làm ticket_code) nên số
 * SX được cấp lúc TẠO LỊCH: lịch huỷ / khách không đến thì số đó bỏ trống, giống phiếu huỷ.
 */
@Service
@RequiredArgsConstructor
public class TicketNumberService {

    /** Lịch hẹn và phiếu sửa xe (cùng một mã). */
    public static final String TYPE_SERVICE = "SX";
    /** Phiếu bán hàng (bán linh kiện, trước đây BLK_xxx). */
    public static final String TYPE_PARTS_SALE = "BH";
    /** Phiếu nhập bù ngày trước (cả sửa xe lẫn bán hàng). */
    public static final String TYPE_BACKFILL = "NB";

    /**
     * Cột booking_code / ticket_code chỉ VARCHAR(20), mà phiếu nhập bổ sung còn nối thêm
     * "-NB1" vào mã phiếu gốc: 6 + "-SX-" + 5 số + "-NB12" = 20.
     */
    static final int MAX_BRANCH_PREFIX = 6;
    private static final String FALLBACK_PREFIX = "MST";
    private static final String KEY_NAMESPACE = "PHIEU:";

    private final DocumentSequenceCounter sequenceCounter;
    private final BranchDirectory branchDirectory;
    private final JdbcTemplate jdbcTemplate;

    /**
     * Cấp mã tiếp theo cho loại phiếu {@code type} của xưởng {@code branchId} (null = xưởng của
     * máy đang thao tác / xưởng mặc định — đúng như {@link BranchStampListener} sẽ ghi lên phiếu).
     * Chạy trong giao dịch tạo phiếu để phiếu lỗi thì trả lại số.
     */
    @Transactional
    public String next(String type, Integer branchId) {
        Integer resolved = branchDirectory.resolve(branchId);
        String base = branchPrefix(branchDirectory.codeOf(resolved)) + "-" + type;
        String key = KEY_NAMESPACE + base;
        String code;
        do {
            code = String.format("%s-%04d", base, sequenceCounter.next(key));
        } while (taken(code));
        return code;
    }

    /** Phòng trường hợp ai đó đã gõ tay đúng mã này, hoặc bộ đếm bị xoá: trùng thì lấy số kế. */
    private boolean taken(String code) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM service_ticket WHERE ticket_code = ?)"
                        + " OR EXISTS(SELECT 1 FROM booking WHERE booking_code = ?)",
                Boolean.class, code, code);
        return Boolean.TRUE.equals(exists);
    }

    /** Ký hiệu xưởng trên mã phiếu: bỏ dấu, viết hoa, chỉ giữ chữ + số, tối đa {@value #MAX_BRANCH_PREFIX} ký tự. */
    static String branchPrefix(String branchCode) {
        if (branchCode == null) return FALLBACK_PREFIX;
        String noMarks = Normalizer.normalize(branchCode.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        String cleaned = noMarks.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (cleaned.isEmpty()) return FALLBACK_PREFIX;
        return cleaned.length() > MAX_BRANCH_PREFIX ? cleaned.substring(0, MAX_BRANCH_PREFIX) : cleaned;
    }
}
