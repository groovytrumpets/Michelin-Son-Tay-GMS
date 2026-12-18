package com.g42.platform.gms.dashboard;

import com.g42.platform.gms.dashboard.api.dto.NotificationCreateDto;
import com.g42.platform.gms.dashboard.api.mapper.StaffNotifyDtoMapper;
import com.g42.platform.gms.dashboard.application.service.StaffNotifyService;
import com.g42.platform.gms.dashboard.domain.entity.StaffNotification;
import com.g42.platform.gms.dashboard.domain.enums.NotificationType;
import com.g42.platform.gms.dashboard.domain.repository.StaffNotifyRepo;
import com.g42.platform.gms.push.application.service.WebPushDispatchService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Thông báo tạo giữa một giao dịch chỉ được đẩy đi sau khi giao dịch commit — giao dịch rollback
 * (VD thu tiền lỗi) thì không ai nhận thông báo "ma" trỏ tới dòng không tồn tại.
 */
@ExtendWith(MockitoExtension.class)
class StaffNotifyServiceTest {

    @Mock private StaffNotifyRepo staffNotifyRepo;
    @Mock private SimpMessagingTemplate simpMessagingTemplate;
    @Mock private StaffNotifyDtoMapper staffNotifyDtoMapper;
    @Mock private WebPushDispatchService webPushDispatchService;
    @InjectMocks private StaffNotifyService service;

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private NotificationCreateDto stubSave() {
        NotificationCreateDto dto = new NotificationCreateDto(7, "Tiêu đề", "Nội dung",
                NotificationType.INFO, false, 1, "/x");
        StaffNotification domain = new StaffNotification(null, 7, "Tiêu đề", "Nội dung",
                NotificationType.INFO, false, 1, null, "/x");
        StaffNotification saved = new StaffNotification(6137, 7, "Tiêu đề", "Nội dung",
                NotificationType.INFO, false, 1, null, "/x");
        when(staffNotifyDtoMapper.toDomain(dto)).thenReturn(domain);
        when(staffNotifyRepo.save(domain)).thenReturn(saved);
        return dto;
    }

    @Test
    void insideTransactionPushesOnlyAfterCommit() {
        NotificationCreateDto dto = stubSave();
        TransactionSynchronizationManager.initSynchronization();

        service.createAndSendManual(dto);

        verify(simpMessagingTemplate, never()).convertAndSendToUser(anyString(), anyString(), any());
        verify(webPushDispatchService, never()).dispatch(any());

        List<TransactionSynchronization> pending = TransactionSynchronizationManager.getSynchronizations();
        pending.forEach(TransactionSynchronization::afterCommit);

        verify(simpMessagingTemplate).convertAndSendToUser(eq("7"), eq("/queue/private-notifications"), any());
        verify(webPushDispatchService).dispatch(any());
    }

    @Test
    void rolledBackTransactionNeverPushes() {
        NotificationCreateDto dto = stubSave();
        TransactionSynchronizationManager.initSynchronization();

        service.createAndSendManual(dto);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(simpMessagingTemplate, never()).convertAndSendToUser(anyString(), anyString(), any());
        verify(webPushDispatchService, never()).dispatch(any());
    }

    @Test
    void withoutTransactionPushesImmediately() {
        NotificationCreateDto dto = stubSave();

        service.createAndSendManual(dto);

        verify(simpMessagingTemplate).convertAndSendToUser(eq("7"), eq("/queue/private-notifications"), any());
        verify(webPushDispatchService).dispatch(any());
    }
}
