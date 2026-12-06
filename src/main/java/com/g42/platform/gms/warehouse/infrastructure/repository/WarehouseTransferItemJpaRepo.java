package com.g42.platform.gms.warehouse.infrastructure.repository;

import com.g42.platform.gms.warehouse.infrastructure.entity.WarehouseTransferItemJpa;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface WarehouseTransferItemJpaRepo extends JpaRepository<WarehouseTransferItemJpa, Integer> {

    List<WarehouseTransferItemJpa> findByTransferIdOrderByTransferItemIdAsc(Integer transferId);

    List<WarehouseTransferItemJpa> findByTransferIdIn(Collection<Integer> transferIds);
}
