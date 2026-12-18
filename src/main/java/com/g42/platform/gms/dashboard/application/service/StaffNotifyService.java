package com.g42.platform.gms.dashboard.application.service;

import com.g42.platform.gms.dashboard.api.dto.NotificationCreateDto;
import com.g42.platform.gms.dashboard.api.dto.NotificationRespondDto;
import com.g42.platform.gms.dashboard.api.mapper.StaffNotifyDtoMapper;
import com.g42.platform.gms.dashboard.domain.entity.StaffNotification;
import com.g42.platform.gms.dashboard.domain.enums.NotificationType;
import com.g42.platform.gms.dashboard.domain.repository.StaffNotifyRepo;
import com.g42.platform.gms.push.application.service.WebPushDispatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class StaffNotifyService {
    private static final Logger log = LoggerFactory.getLogger(StaffNotifyService.class);
    @Autowired
    private StaffNotifyRepo staffNotifyRepo;
    @Autowired
    private SimpMessagingTemplate simpMessagingTemplate;
    @Autowired
    private StaffNotifyDtoMapper staffNotifyDtoMapper;
    @Autowired
    private WebPushDispatchService webPushDispatchService;

    public void sendNotification(StaffNotification saved) {
        if (saved.getStaffId()==null) {

            simpMessagingTemplate.convertAndSend("/topic/public-notifications", saved);
        }else {
            simpMessagingTemplate.convertAndSendToUser(saved.getStaffId().toString(), "/queue/private-notifications", saved);
        }

        // Đẩy thông báo cấp hệ điều hành (Web Push) để nhận cả khi đã tắt web.
        // Chạy bất đồng bộ; nếu chưa cấu hình VAPID thì tự no-op.
        webPushDispatchService.dispatch(saved);
    }
    @Transactional
    public void createAndSendManual(NotificationCreateDto dto) {
        StaffNotification staffNotification = staffNotifyDtoMapper.toDomain(dto);
        staffNotification.setIsRead(false);
        staffNotification.setSentAt(LocalDateTime.now());

        StaffNotification saved = staffNotifyRepo.save(staffNotification);
        sendAfterCommit(saved);
    }

    /**
     * Chỉ đẩy WebSocket + Web Push khi dòng thông báo ĐÃ được lưu thật.
     *
     * Thông báo hay được tạo giữa một giao dịch lớn (VD thu tiền phiếu bán linh kiện → tạo và
     * xác nhận phiếu xuất kho → báo quản lý). Trước đây đẩy ngay lúc save: nếu giao dịch đó lỗi
     * và rollback thì dòng thông báo biến mất nhưng mọi người đã nhận "Phiếu xuất kho XK-... đã
     * được xác nhận" — bấm vào là PUT /isReaded lỗi "Staff Notification Not Found".
     */
    private void sendAfterCommit(StaffNotification saved) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            sendNotification(saved);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    sendNotification(saved);
                } catch (RuntimeException e) {
                    // Dữ liệu đã lưu xong; lỗi đẩy thông báo không được làm hỏng request
                    log.warn("Không đẩy được thông báo #{} cho nhân viên {}: {}",
                            saved.getNotificationId(), saved.getStaffId(), e.getMessage());
                }
            }
        });
    }
    @Transactional
    public void createNotificationAssignAuto(Integer staffId, String title, String message, Integer sendBy,String url) {
        NotificationCreateDto dto = new NotificationCreateDto(staffId,title,message, NotificationType.INFO,false,sendBy,url);
        createAndSendManual(dto);
    }

    public List<NotificationRespondDto> getMyNotifications(Integer staffId) {
        List<StaffNotification> staffNotification = staffNotifyRepo.getMyNotification(staffId);
        return staffNotification.stream().map(staffNotifyDtoMapper::toDto).toList();
    }

    public void markAsRead(Integer notificationId) {
        staffNotifyRepo.markAsRead(notificationId);
    }
}
