package com.g42.platform.gms.service_ticket_management.application.service;

import com.g42.platform.gms.auth.repository.CustomerProfileRepository;
import com.g42.platform.gms.booking.customer.domain.repository.BookingRepository;
import com.g42.platform.gms.customer.application.service.CustomerPhoneService;
import com.g42.platform.gms.dashboard.application.service.StaffNotifyService;
import com.g42.platform.gms.service_ticket_management.api.dto.manage.UpdateServiceTicketRequest;
import com.g42.platform.gms.service_ticket_management.domain.entity.OdometerReading;
import com.g42.platform.gms.service_ticket_management.domain.entity.ServiceTicket;
import com.g42.platform.gms.service_ticket_management.domain.enums.TicketStatus;
import com.g42.platform.gms.service_ticket_management.domain.exception.CheckInException;
import com.g42.platform.gms.service_ticket_management.domain.repository.OdometerReadingRepo;
import com.g42.platform.gms.service_ticket_management.domain.repository.ServiceTicketRepo;
import com.g42.platform.gms.vehicle.repository.VehicleRepository;
import com.g42.platform.gms.vehicle.service.VehicleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Sửa "Ki-lô-mét" ở đầu phiếu (PUT /api/service-ticket/manage/tickets/{code}). Phiếu ST-NB-0018 (nhập bù,
 * chưa có dòng odometer_history) từng lỗi 500 vì dòng mới không có recorded_by (NOT NULL).
 */
@ExtendWith(MockitoExtension.class)
class ServiceTicketAdvisorOdometerTest {

    private static final String CODE = "ST-NB-0018";
    private static final LocalDateTime RECEIVED = LocalDateTime.of(2026, 12, 15, 0, 0);

    @Mock ServiceTicketRepo serviceTicketRepo;
    @Mock BookingRepository bookingRepository;
    @Mock ServiceTicketManageService manageService;
    @Mock TicketAssignmentService ticketAssignmentService;
    @Mock StaffNotifyService staffNotifyService;
    @Mock CustomerProfileRepository customerRepository;
    @Mock VehicleRepository vehicleRepository;
    @Mock OdometerReadingRepo odometerReadingRepo;
    @Mock CustomerPhoneService customerPhoneService;
    @Mock VehicleService vehicleService;

    @InjectMocks ServiceTicketAdvisorService service;

    private ServiceTicket ticket;

    @BeforeEach
    void setUp() {
        ticket = new ServiceTicket();
        ticket.setServiceTicketId(944);
        ticket.setTicketCode(CODE);
        ticket.setVehicleId(1147);
        ticket.setCreatedBy(24);
        ticket.setTicketStatus(TicketStatus.PAID);
        ticket.setReceivedAt(RECEIVED);
        when(serviceTicketRepo.findByTicketCode(CODE)).thenReturn(Optional.of(ticket));
    }

    private static UpdateServiceTicketRequest kmOnly(int km) {
        UpdateServiceTicketRequest request = new UpdateServiceTicketRequest();
        request.setOdometerKm(km);
        return request;
    }

    private static OdometerReading reading(int km, LocalDateTime at) {
        OdometerReading r = new OdometerReading();
        r.setReading(km);
        r.setRecordedAt(at);
        return r;
    }

    private OdometerReading savedReading() {
        ArgumentCaptor<OdometerReading> captor = ArgumentCaptor.forClass(OdometerReading.class);
        verify(odometerReadingRepo).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void newReadingRecordsStaffWhoSavedAndTheVisitTime() {
        when(odometerReadingRepo.findByServiceTicketId(944)).thenReturn(List.of());
        when(odometerReadingRepo.findLatestByVehicleId(1147))
                .thenReturn(Optional.of(reading(48_000, RECEIVED.minusMonths(3))));

        service.updateEstimate(CODE, kmOnly(50_500), 31);

        OdometerReading saved = savedReading();
        assertEquals(31, saved.getRecordedBy());
        assertEquals(944, saved.getServiceTicketId());
        assertEquals(1147, saved.getVehicleId());
        assertEquals(50_500, saved.getReading());
        assertEquals(RECEIVED, saved.getRecordedAt());
        assertEquals(48_000, saved.getPreviousReading());
        assertFalse(saved.getRollbackDetected());
    }

    @Test
    void withoutLoggedInStaffFallsBackToTicketCreator() {
        when(odometerReadingRepo.findByServiceTicketId(944)).thenReturn(List.of());
        when(odometerReadingRepo.findLatestByVehicleId(1147)).thenReturn(Optional.empty());

        service.updateEstimate(CODE, kmOnly(50_500), null);

        assertEquals(24, savedReading().getRecordedBy());
    }

    @Test
    void lowerThanEarlierVisitIsFlaggedAsRollback() {
        when(odometerReadingRepo.findByServiceTicketId(944)).thenReturn(List.of());
        when(odometerReadingRepo.findLatestByVehicleId(1147))
                .thenReturn(Optional.of(reading(60_000, RECEIVED.minusDays(10))));

        service.updateEstimate(CODE, kmOnly(50_500), 31);

        assertTrue(savedReading().getRollbackDetected());
    }

    @Test
    void laterVisitIsNotThePreviousReadingOfABackfilledTicket() {
        when(odometerReadingRepo.findByServiceTicketId(944)).thenReturn(List.of());
        when(odometerReadingRepo.findLatestByVehicleId(1147))
                .thenReturn(Optional.of(reading(60_000, RECEIVED.plusDays(3))));

        service.updateEstimate(CODE, kmOnly(50_500), 31);

        OdometerReading saved = savedReading();
        assertNull(saved.getPreviousReading());
        assertFalse(saved.getRollbackDetected());
    }

    @Test
    void existingReadingOfTheTicketIsUpdatedInPlace() {
        OdometerReading own = reading(50_000, RECEIVED);
        own.setReadingId(7);
        own.setRecordedBy(24);
        when(odometerReadingRepo.findByServiceTicketId(944)).thenReturn(List.of(own));

        service.updateEstimate(CODE, kmOnly(50_500), 31);

        OdometerReading saved = savedReading();
        assertEquals(7, saved.getReadingId());
        assertEquals(50_500, saved.getReading());
        assertEquals(24, saved.getRecordedBy());
    }

    @Test
    void zeroKmIsAFieldErrorNotAServerError() {
        CheckInException e = assertThrows(CheckInException.class,
                () -> service.updateEstimate(CODE, kmOnly(0), 31));

        assertEquals("odometerKm", e.getField());
        verify(odometerReadingRepo, never()).save(any());
    }
}
