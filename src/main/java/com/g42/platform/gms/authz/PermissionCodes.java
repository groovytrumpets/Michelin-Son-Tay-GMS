package com.g42.platform.gms.authz;

/**
 * Danh mục mã quyền — bản sao trong code của bảng {@code permission}.
 *
 * <p>Hằng số ở đây tồn tại vì {@code @PreAuthorize} là annotation: giá trị phải
 * là hằng biết được lúc biên dịch, không đọc từ DB được. Bảng {@code permission}
 * (changeset 038) và lớp này phải luôn khớp nhau — {@code PermissionCatalogCheck}
 * đối chiếu hai bên lúc khởi động và ghi cảnh báo nếu lệch.
 *
 * <p>Phần ĐỘNG không nằm ở đây mà ở bảng {@code role_permission}: vai trò nào
 * được cấp mã nào là do admin cấu hình ở /role-permission-config. Thêm hằng số
 * mới vào lớp này thì phải thêm cả changeset seed dòng tương ứng vào
 * {@code permission}, nếu không màn cấu hình sẽ không thấy quyền đó để bật.
 */
public final class PermissionCodes {

    private PermissionCodes() {
    }

    /** Toàn bộ mã quyền code biết tới, đọc bằng reflection từ chính các hằng số bên dưới. */
    public static java.util.Set<String> all() {
        return Holder.ALL;
    }

    /** Dựng một lần, lúc lớp được nạp. */
    private static final class Holder {
        private static final java.util.Set<String> ALL = scan();

        private static java.util.Set<String> scan() {
            java.util.Set<String> codes = new java.util.LinkedHashSet<>();
            for (java.lang.reflect.Field field : PermissionCodes.class.getDeclaredFields()) {
                if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                if (field.getType() != String.class) continue;
                try {
                    Object value = field.get(null);
                    if (value != null) codes.add((String) value);
                } catch (IllegalAccessException ignored) {
                    // hằng số public static final, không vào nhánh này
                }
            }
            return java.util.Collections.unmodifiableSet(codes);
        }
    }

    // ---- Khách hàng & Lịch hẹn ----
    public static final String CUSTOMER_VIEW = "CUSTOMER_VIEW";
    public static final String CUSTOMER_CREATE = "CUSTOMER_CREATE";
    public static final String CUSTOMER_EDIT = "CUSTOMER_EDIT";
    public static final String CUSTOMER_DELETE = "CUSTOMER_DELETE";
    public static final String CUSTOMER_MERGE = "CUSTOMER_MERGE";
    public static final String CUSTOMER_IMPORT = "CUSTOMER_IMPORT";

    public static final String VEHICLE_VIEW = "VEHICLE_VIEW";
    public static final String VEHICLE_CREATE = "VEHICLE_CREATE";
    public static final String VEHICLE_EDIT = "VEHICLE_EDIT";
    public static final String VEHICLE_DELETE = "VEHICLE_DELETE";

    public static final String BOOKING_VIEW = "BOOKING_VIEW";
    public static final String BOOKING_CREATE = "BOOKING_CREATE";
    public static final String BOOKING_EDIT = "BOOKING_EDIT";
    public static final String BOOKING_DELETE = "BOOKING_DELETE";

    public static final String PARTS_SALE_VIEW = "PARTS_SALE_VIEW";
    public static final String PARTS_SALE_CREATE = "PARTS_SALE_CREATE";
    public static final String PARTS_SALE_EDIT = "PARTS_SALE_EDIT";

    // ---- Dịch vụ & Xưởng ----
    public static final String SERVICE_TICKET_VIEW = "SERVICE_TICKET_VIEW";
    public static final String SERVICE_TICKET_CREATE = "SERVICE_TICKET_CREATE";
    public static final String SERVICE_TICKET_EDIT = "SERVICE_TICKET_EDIT";
    public static final String SERVICE_TICKET_DELETE = "SERVICE_TICKET_DELETE";
    public static final String SERVICE_TICKET_ASSIGN = "SERVICE_TICKET_ASSIGN";
    public static final String SERVICE_TICKET_PAYMENT = "SERVICE_TICKET_PAYMENT";
    /** Giảm giá tay trên dòng báo giá (không qua mã) — kiểm tra trong EstimateService. */
    public static final String SERVICE_TICKET_DISCOUNT = "SERVICE_TICKET_DISCOUNT";
    /**
     * Huỷ phiếu bị tạo trùng kể cả đã hoàn thành / đã thanh toán (huỷ hoá đơn, trả hàng về kho).
     * Chỉ ADMIN — xem ROLE_RESTRICTED. Changeset 052-4.
     */
    public static final String SERVICE_TICKET_CANCEL_DUPLICATE = "SERVICE_TICKET_CANCEL_DUPLICATE";
    /**
     * Chuyển phiếu bị gán nhầm sang khách hàng / xe khác. Phiếu đã thu tiền thì
     * TicketCustomerReassignService đòi thêm vai trò ADMIN / MANAGER. Changeset 056-2.
     */
    public static final String SERVICE_TICKET_REASSIGN_CUSTOMER = "SERVICE_TICKET_REASSIGN_CUSTOMER";

    public static final String TICKET_BACKFILL_VIEW = "TICKET_BACKFILL_VIEW";
    public static final String TICKET_BACKFILL_EDIT = "TICKET_BACKFILL_EDIT";

    public static final String TECHNICIAN_TASK_VIEW = "TECHNICIAN_TASK_VIEW";
    public static final String TECHNICIAN_TASK_EDIT = "TECHNICIAN_TASK_EDIT";

    public static final String SERVICE_CATALOG_VIEW = "SERVICE_CATALOG_VIEW";
    public static final String SERVICE_CATALOG_CREATE = "SERVICE_CATALOG_CREATE";
    public static final String SERVICE_CATALOG_EDIT = "SERVICE_CATALOG_EDIT";
    public static final String SERVICE_CATALOG_DELETE = "SERVICE_CATALOG_DELETE";

    // ---- Kho & Phụ tùng ----
    public static final String WAREHOUSE_VIEW = "WAREHOUSE_VIEW";
    public static final String WAREHOUSE_EDIT = "WAREHOUSE_EDIT";

    public static final String WAREHOUSE_CONFIG_VIEW = "WAREHOUSE_CONFIG_VIEW";
    public static final String WAREHOUSE_CONFIG_EDIT = "WAREHOUSE_CONFIG_EDIT";

    public static final String ITEM_VIEW = "ITEM_VIEW";
    public static final String ITEM_CREATE = "ITEM_CREATE";
    public static final String ITEM_EDIT = "ITEM_EDIT";
    public static final String ITEM_DELETE = "ITEM_DELETE";

    public static final String STOCK_ENTRY_VIEW = "STOCK_ENTRY_VIEW";
    public static final String STOCK_ENTRY_CREATE = "STOCK_ENTRY_CREATE";
    public static final String STOCK_ENTRY_EDIT = "STOCK_ENTRY_EDIT";
    public static final String STOCK_ENTRY_DELETE = "STOCK_ENTRY_DELETE";

    public static final String STOCK_ISSUE_VIEW = "STOCK_ISSUE_VIEW";
    public static final String STOCK_ISSUE_CREATE = "STOCK_ISSUE_CREATE";
    public static final String STOCK_ISSUE_EDIT = "STOCK_ISSUE_EDIT";
    public static final String STOCK_ISSUE_DELETE = "STOCK_ISSUE_DELETE";

    public static final String STOCK_RETURN_VIEW = "STOCK_RETURN_VIEW";
    public static final String STOCK_RETURN_CREATE = "STOCK_RETURN_CREATE";
    public static final String STOCK_RETURN_EDIT = "STOCK_RETURN_EDIT";
    public static final String STOCK_RETURN_DELETE = "STOCK_RETURN_DELETE";

    /** Phiếu điều chuyển nội bộ giữa các kho (Liquibase 058). */
    public static final String STOCK_TRANSFER_VIEW = "STOCK_TRANSFER_VIEW";
    public static final String STOCK_TRANSFER_CREATE = "STOCK_TRANSFER_CREATE";

    public static final String PRICING_VIEW = "PRICING_VIEW";
    public static final String PRICING_EDIT = "PRICING_EDIT";

    public static final String WAREHOUSE_REPORT_VIEW = "WAREHOUSE_REPORT_VIEW";

    // ---- Nhân sự ----
    public static final String STAFF_VIEW = "STAFF_VIEW";
    public static final String STAFF_CREATE = "STAFF_CREATE";
    public static final String STAFF_EDIT = "STAFF_EDIT";
    public static final String STAFF_DELETE = "STAFF_DELETE";

    public static final String EMPLOYEE_VIEW = "EMPLOYEE_VIEW";
    public static final String EMPLOYEE_EDIT = "EMPLOYEE_EDIT";

    public static final String ROLE_PERMISSION_VIEW = "ROLE_PERMISSION_VIEW";
    public static final String ROLE_PERMISSION_EDIT = "ROLE_PERMISSION_EDIT";

    public static final String STAFF_NOTIFICATION_VIEW = "STAFF_NOTIFICATION_VIEW";
    public static final String STAFF_NOTIFICATION_SEND = "STAFF_NOTIFICATION_SEND";

    // ---- Ca làm & Chấm công ----
    public static final String SHIFT_VIEW = "SHIFT_VIEW";
    public static final String SHIFT_EDIT = "SHIFT_EDIT";

    public static final String ATTENDANCE_VIEW = "ATTENDANCE_VIEW";
    public static final String ATTENDANCE_EDIT = "ATTENDANCE_EDIT";

    public static final String ATTENDANCE_LOCATION_VIEW = "ATTENDANCE_LOCATION_VIEW";
    public static final String ATTENDANCE_LOCATION_EDIT = "ATTENDANCE_LOCATION_EDIT";

    public static final String ATTENDANCE_REQUEST_VIEW = "ATTENDANCE_REQUEST_VIEW";
    public static final String ATTENDANCE_REQUEST_APPROVE = "ATTENDANCE_REQUEST_APPROVE";

    // ---- Marketing & CSKH ----
    public static final String PROMOTION_VIEW = "PROMOTION_VIEW";
    public static final String PROMOTION_CREATE = "PROMOTION_CREATE";
    public static final String PROMOTION_EDIT = "PROMOTION_EDIT";
    public static final String PROMOTION_DELETE = "PROMOTION_DELETE";

    public static final String POST_VIEW = "POST_VIEW";
    public static final String POST_CREATE = "POST_CREATE";
    public static final String POST_EDIT = "POST_EDIT";
    public static final String POST_DELETE = "POST_DELETE";
    public static final String POST_PUBLISH = "POST_PUBLISH";

    public static final String ITEM_POST_VIEW = "ITEM_POST_VIEW";
    public static final String ITEM_POST_CREATE = "ITEM_POST_CREATE";
    public static final String ITEM_POST_EDIT = "ITEM_POST_EDIT";
    public static final String ITEM_POST_DELETE = "ITEM_POST_DELETE";

    public static final String MEDIA_VIEW = "MEDIA_VIEW";
    public static final String MEDIA_UPLOAD = "MEDIA_UPLOAD";
    public static final String MEDIA_DELETE = "MEDIA_DELETE";

    public static final String SITE_CONFIG_VIEW = "SITE_CONFIG_VIEW";
    public static final String SITE_CONFIG_EDIT = "SITE_CONFIG_EDIT";

    public static final String RECRUITMENT_VIEW = "RECRUITMENT_VIEW";
    public static final String RECRUITMENT_EDIT = "RECRUITMENT_EDIT";

    public static final String FEEDBACK_VIEW = "FEEDBACK_VIEW";
    public static final String FEEDBACK_EDIT = "FEEDBACK_EDIT";

    /** Đánh giá sao từng mặt hàng trên website (/item-review-management). Changeset 053-5. */
    public static final String ITEM_REVIEW_VIEW = "ITEM_REVIEW_VIEW";
    public static final String ITEM_REVIEW_EDIT = "ITEM_REVIEW_EDIT";

    public static final String CAMPAIGN_VIEW = "CAMPAIGN_VIEW";
    public static final String CAMPAIGN_SEND = "CAMPAIGN_SEND";

    /** Màn gọi chăm sóc khách (/customer-care-calls). Changeset 045-3. */
    public static final String CUSTOMER_CARE_VIEW = "CUSTOMER_CARE_VIEW";
    public static final String CUSTOMER_CARE_CALL = "CUSTOMER_CARE_CALL";

    public static final String LOYALTY_VIEW = "LOYALTY_VIEW";
    public static final String LOYALTY_EDIT = "LOYALTY_EDIT";

    // ---- Báo cáo & Tài chính ----
    public static final String REPORT_CUSTOMER_VIEW = "REPORT_CUSTOMER_VIEW";
    public static final String REVENUE_VIEW = "REVENUE_VIEW";
    /**
     * Màn /report-export: xuất file Excel tổng hợp (danh bạ khách, doanh thu sản phẩm, tồn kho,
     * phiếu dịch vụ, biên lợi nhuận) sau khi xác minh mã gửi về email tài khoản. Changeset 057-1.
     */
    public static final String REPORT_DATA_EXPORT = "REPORT_DATA_EXPORT";
    public static final String KPI_VIEW = "KPI_VIEW";
    public static final String KPI_EDIT = "KPI_EDIT";
    public static final String GOOGLE_INSIGHTS_VIEW = "GOOGLE_INSIGHTS_VIEW";
    public static final String GOOGLE_INSIGHTS_CONFIG = "GOOGLE_INSIGHTS_CONFIG";

    // ---- Hệ thống ----
    public static final String MASTER_DATA_VIEW = "MASTER_DATA_VIEW";
    public static final String MASTER_DATA_EDIT = "MASTER_DATA_EDIT";
    public static final String SYSTEM_LOG_VIEW = "SYSTEM_LOG_VIEW";
    public static final String BACKEND_LOG_VIEW = "BACKEND_LOG_VIEW";
    public static final String BUG_REPORT_VIEW = "BUG_REPORT_VIEW";
    public static final String BUG_REPORT_EDIT = "BUG_REPORT_EDIT";

    /** Màn /zalo-oa-config. CONFIG lộ được secret key + token gửi tin nên khoá ở MANAGER. Changeset 053-5. */
    public static final String ZALO_OA_VIEW = "ZALO_OA_VIEW";
    public static final String ZALO_OA_CONFIG = "ZALO_OA_CONFIG";

    // ---- Biểu mẫu chứng từ ----
    public static final String DOCUMENT_TEMPLATE_VIEW = "DOCUMENT_TEMPLATE_VIEW";
    public static final String DOCUMENT_TEMPLATE_EDIT = "DOCUMENT_TEMPLATE_EDIT";
    public static final String DOCUMENT_TEMPLATE_DELETE = "DOCUMENT_TEMPLATE_DELETE";

    // ---- Sao lưu & thùng rác (/data-backup). Changeset 050-2. ----
    /** Xem màn: dung lượng CSDL, lịch sử sao lưu, dữ liệu và ảnh đã xoá. */
    public static final String DATA_SAFETY_VIEW = "DATA_SAFETY_VIEW";
    /** Tải toàn bộ CSDL về máy — gồm cả PII và mật khẩu đã băm. */
    public static final String DATA_BACKUP_EXPORT = "DATA_BACKUP_EXPORT";
    public static final String DATA_TRASH_RESTORE = "DATA_TRASH_RESTORE";
    /** Xoá hẳn ảnh trong thùng rác khỏi Cloudinary. */
    public static final String DATA_TRASH_PURGE = "DATA_TRASH_PURGE";

    /**
     * Mã quyền chỉ được phép nằm ở vài vai trò cố định, bất kể ma trận ở
     * /role-permission-config nói gì. ADMIN không cần liệt kê — luôn có tất cả.
     *
     * <p>Sinh ra cho màn sao lưu: bản sao lưu chứa toàn bộ dữ liệu khách và mật khẩu
     * đã băm, yêu cầu là "chỉ Admin và Quản lý". Để là quyền động bình thường thì một
     * cú tick nhầm cho lễ tân là đủ lộ cả CSDL. Chặn ở hai chỗ: lúc lưu ma trận
     * (RolePermissionService bỏ mã ra) và lúc suy quyền (PermissionResolver lọc lại,
     * phòng ai đó chèn thẳng vào bảng role_permission).
     *
     * <p>Tập rỗng = chỉ ADMIN, không vai trò nào khác được cấp (VD huỷ phiếu trùng đã thu tiền).
     */
    private static final java.util.Map<String, java.util.Set<String>> ROLE_RESTRICTED = java.util.Map.of(
            DATA_SAFETY_VIEW, java.util.Set.of("MANAGER"),
            DATA_BACKUP_EXPORT, java.util.Set.of("MANAGER"),
            DATA_TRASH_RESTORE, java.util.Set.of("MANAGER"),
            DATA_TRASH_PURGE, java.util.Set.of("MANAGER"),
            ZALO_OA_CONFIG, java.util.Set.of("MANAGER"),
            SERVICE_TICKET_CANCEL_DUPLICATE, java.util.Set.of());

    /** Các vai trò (ngoài ADMIN) được cấp mã này; null = vai trò nào cũng được. */
    public static java.util.Set<String> allowedRolesFor(String code) {
        return code == null ? null : ROLE_RESTRICTED.get(code);
    }

    /** Vai trò này (mã không tiền tố ROLE_) có được phép giữ mã quyền này không. */
    public static boolean isAllowedForRole(String code, String roleCode) {
        java.util.Set<String> allowed = allowedRolesFor(code);
        return allowed == null || (roleCode != null && allowed.contains(roleCode));
    }
}
