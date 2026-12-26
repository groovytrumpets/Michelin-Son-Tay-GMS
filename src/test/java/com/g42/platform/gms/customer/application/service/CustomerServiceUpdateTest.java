package com.g42.platform.gms.customer.application.service;

import com.g42.platform.gms.auth.entity.CustomerStatus;
import com.g42.platform.gms.customer.api.dto.CustomerUpdateDto;
import com.g42.platform.gms.customer.api.mapper.CustomerDtoMapper;
import com.g42.platform.gms.customer.domain.entity.CustomerAuth;
import com.g42.platform.gms.customer.domain.entity.CustomerProfile;
import com.g42.platform.gms.customer.domain.exception.CustomerException;
import com.g42.platform.gms.customer.domain.repository.CustomerRepo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceUpdateTest {

    @Mock
    private CustomerRepo customerRepo;
    @Mock
    private CustomerDtoMapper customerDtoMapper;
    @Mock
    private CustomerRankingService customerRankingService;
    @Mock
    private CustomerPhoneService customerPhoneService;
    @InjectMocks
    private CustomerService service;

    private static CustomerProfile profile(int id, String code) {
        CustomerProfile profile = new CustomerProfile();
        profile.setCustomerId(id);
        profile.setFullName("Anh Long");
        profile.setCustomerCode(code);
        return profile;
    }

    /** Khách tạo lúc đặt lịch không có dòng customer_auth — trước đây sửa luôn báo "Customer not found!". */
    @Test
    void guestWithoutAccountCanBeEditedAndGetsACode() {
        CustomerProfile guest = profile(1086, null);
        when(customerRepo.findProflieById(1086)).thenReturn(guest);
        when(customerRepo.findAuthById(1086)).thenReturn(null);
        when(customerRepo.updateCustomer(any(), any(), isNull())).thenReturn(true);

        CustomerUpdateDto dto = new CustomerUpdateDto();
        dto.setAddress("Số 1 Lê Lợi");
        dto.setDob(LocalDate.of(1990, 5, 20));
        service.updateCustomer(1086, dto);

        assertThat(guest.getAddress()).isEqualTo("Số 1 Lê Lợi");
        assertThat(guest.getDob()).isEqualTo(LocalDate.of(1990, 5, 20));
        assertThat(guest.getCustomerCode()).isEqualTo("KH01086");
    }

    @Test
    void nullKeepsTheOldValueButClearFieldsErasesIt() {
        CustomerProfile customer = profile(44, "KH00044");
        customer.setAddress("Số 1 Lê Lợi");
        customer.setNote("ghi chú cũ");
        customer.setDob(LocalDate.of(1990, 5, 20));
        when(customerRepo.findProflieById(44)).thenReturn(customer);
        when(customerRepo.findAuthById(44)).thenReturn(new CustomerAuth());
        when(customerRepo.updateCustomer(any(), any(), any())).thenReturn(true);

        CustomerUpdateDto dto = new CustomerUpdateDto();
        dto.setClearFields(List.of("address", "dob", "fullName", "customerCode", "khongTonTai"));
        service.updateCustomer(44, dto);

        assertThat(customer.getAddress()).isNull();
        assertThat(customer.getDob()).isNull();
        assertThat(customer.getNote()).isEqualTo("ghi chú cũ");
        // Định danh không xoá được qua clearFields
        assertThat(customer.getFullName()).isEqualTo("Anh Long");
        assertThat(customer.getCustomerCode()).isEqualTo("KH00044");
    }

    @Test
    void sharedWalkInProfileStaysLocked() {
        when(customerRepo.findProflieById(1118))
                .thenReturn(profile(1118, WalkInCustomerService.WALK_IN_CUSTOMER_CODE));

        CustomerUpdateDto dto = new CustomerUpdateDto();
        dto.setFullName("Tên khác");
        assertThatThrownBy(() -> service.updateCustomer(1118, dto)).isInstanceOf(CustomerException.class);
        verify(customerRepo, never()).updateCustomer(any(), any(), any());
    }

    @Test
    void accountOnlyActionsOnAGuestAreRejectedWithAReason() {
        when(customerRepo.findProflieById(1088)).thenReturn(profile(1088, null));
        when(customerRepo.findAuthById(1088)).thenReturn(null);

        CustomerUpdateDto dto = new CustomerUpdateDto();
        dto.setStatus(CustomerStatus.ACTIVE);
        assertThatThrownBy(() -> service.updateCustomer(1088, dto)).hasMessageContaining("chưa có tài khoản");
        assertThatThrownBy(() -> service.lockedCustomer(1088)).hasMessageContaining("chưa có tài khoản");
        assertThatThrownBy(() -> service.deleteCustomer(1088)).hasMessageContaining("chưa có tài khoản");
    }
}
