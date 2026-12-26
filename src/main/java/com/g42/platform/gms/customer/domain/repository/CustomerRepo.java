package com.g42.platform.gms.customer.domain.repository;


import com.g42.platform.gms.customer.api.dto.CustomerCreateDto;
import com.g42.platform.gms.customer.api.dto.CustomerDuplicateCheckDto;
import com.g42.platform.gms.customer.domain.entity.CustomerAuth;
import com.g42.platform.gms.customer.domain.entity.CustomerProfile;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;

@Repository
public interface CustomerRepo {
    CustomerProfile createNewCustomerProfile(CustomerCreateDto customerDto);

    CustomerAuth createNewCustomerAuth(CustomerCreateDto customerCreateDto,CustomerProfile customerProfile);

    Page<CustomerProfile> getListOfCustomers(int page,int size, LocalDate date, Boolean isGuest, String search, String status);

    /** Hồ sơ khách, không đòi khách phải có tài khoản đăng nhập (customer_auth). */
    CustomerProfile findProflieById(Integer customerId);

    /** Tài khoản đăng nhập của khách; null với khách vãng lai chưa có tài khoản. */
    CustomerAuth findAuthById(Integer customerId);

    boolean updateCustomer(Integer customerId, CustomerProfile customerProfile, CustomerAuth customerAuth);

    CustomerProfile findCustomerById(Integer customerId);

    /** Ném lỗi nếu mã khách hàng đã được hồ sơ khác sử dụng. */
    void ensureCustomerCodeAvailable(String customerCode, Integer selfCustomerId);

    /** Mã khách hàng đã được hồ sơ khác sử dụng chưa. */
    boolean isCustomerCodeTaken(String customerCode, Integer selfCustomerId);

    /** Ném lỗi nếu email đã được hồ sơ khác sử dụng — email là định danh đăng nhập nên phải duy nhất. */
    void ensureEmailAvailable(String email, Integer selfCustomerId);

    /** Ném lỗi nếu số điện thoại đã được hồ sơ khác sử dụng — SĐT là định danh chính của khách. */
    void ensurePhoneAvailable(String phone, Integer selfCustomerId);

    /** Tra trước xem SĐT/email đã có hồ sơ nào giữ chưa, dùng cho kiểm tra tức thời trên form. */
    CustomerDuplicateCheckDto checkDuplicate(String phone, String email, Integer excludeCustomerId);
}
