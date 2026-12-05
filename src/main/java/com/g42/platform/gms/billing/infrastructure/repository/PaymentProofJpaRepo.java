package com.g42.platform.gms.billing.infrastructure.repository;

import com.g42.platform.gms.billing.infrastructure.entity.PaymentProofJpa;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentProofJpaRepo extends JpaRepository<PaymentProofJpa, Integer> {

    List<PaymentProofJpa> findByServiceTicketIdOrderByCreatedAtAscPaymentProofIdAsc(Integer serviceTicketId);

    long countByServiceTicketId(Integer serviceTicketId);

    /** Chứng từ của nhiều phiếu một lượt — báo cáo khách hàng hiện ảnh dưới từng phiếu. */
    List<PaymentProofJpa> findByServiceTicketIdInOrderByServiceTicketIdAscCreatedAtAscPaymentProofIdAsc(
            Collection<Integer> serviceTicketIds);

    Optional<PaymentProofJpa> findByPaymentProofIdAndServiceTicketId(Integer paymentProofId, Integer serviceTicketId);
}
