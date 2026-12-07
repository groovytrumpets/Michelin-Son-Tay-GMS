package com.g42.platform.gms.warehouse.infrastructure.repository.impl;

import com.g42.platform.gms.warehouse.api.dto.WarehouseDetailDto;
import com.g42.platform.gms.warehouse.domain.entity.CatalogItem;
import com.g42.platform.gms.warehouse.domain.entity.Warehouse;
import com.g42.platform.gms.warehouse.domain.entity.WarehousePricing;
import com.g42.platform.gms.warehouse.domain.enums.CatalogItemType;
import com.g42.platform.gms.warehouse.domain.repository.WarehouseDetailProjection;
import com.g42.platform.gms.warehouse.domain.repository.WarehouseRepo;
import com.g42.platform.gms.warehouse.infrastructure.entity.CatalogItemJpa;
import com.g42.platform.gms.warehouse.infrastructure.entity.InventoryJpa;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import com.g42.platform.gms.warehouse.infrastructure.mapper.*;
import com.g42.platform.gms.warehouse.infrastructure.repository.*;
import com.g42.platform.gms.warehouse.infrastructure.specification.CatalogItemSpecification;
import lombok.AllArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import com.g42.platform.gms.common.enums.WarehouseTypeEnum;

@Repository
public class WarehouseRepoImpl implements WarehouseRepo {
    @Autowired
    private WarehouseJpaMapper warehouseJpaMapper;
    @Autowired
    private WarehousePricingJpaMapper warehousePricingJpaMapper;
    @Autowired
    private InventoryJpaMapper inventoryJpaMapper;
    @Autowired
    private InventoryTransactionJpaMapper inventoryTransactionJpaMapper;
    @Autowired
    private StockTransferJpaMapper stockTransferJpaMapper;
    @Autowired
    private WarehouseJpaRepo  warehouseJpaRepo;
    @Autowired
    private WarehousePricingJpaRepo warehousePricingJpaRepo;
    @Autowired
    private InventoryJpaRepo inventoryJpaRepo;
    @Autowired
    private StockTransferJpaRepo stockTransferJpaRepo;
    @Autowired
    private InventoryTransactionJpaRepo inventoryTransactionJpaRepo;
    @Autowired
    private CatalogItemJpaRepo catalogItemJpaRepo;
    @Autowired
    private CatalogItemJpaMapper catalogItemJpaMapper;

    /** Ký tự coi như "không có" khi so khớp kiểu bỏ dấu ngăn cách (Java và SQL phải dùng CÙNG bộ này). */
    private static final String[] SEARCH_SEPARATORS = {" ", "/", "-", ".", "_", ","};
    /** Trường so khớp kiểu bỏ dấu ngăn cách — chỉ trường ngắn, không đụng searchKey 2000 ký tự. */
    private static final String[] COMPACT_SEARCH_FIELDS = {"itemName", "sku", "partNumber", "barcode"};

    static String compactSearchText(String text) {
        String result = text;
        for (String separator : SEARCH_SEPARATORS) {
            result = result.replace(separator, "");
        }
        return result;
    }

    private static Expression<String> stripSearchSeparators(CriteriaBuilder cb, Expression<String> expr) {
        Expression<String> result = expr;
        for (String separator : SEARCH_SEPARATORS) {
            result = cb.function("replace", String.class, result, cb.literal(separator), cb.literal(""));
        }
        return result;
    }

    @Override
    public Page<CatalogItem> getListOfCatalogItems
            (int page, int size, CatalogItemType itemType, Boolean isActive, String search, Integer brandId, Integer productLineId, Integer categoryId, BigDecimal minPrice, BigDecimal maxPrice, String sortBy, String vehicleBrand, String vehicleModel, Collection<Integer> warehouseIds, Collection<Integer> categoryIds, Collection<CatalogItemType> itemTypes)
    {
        Sort sort = Sort.by(Sort.Direction.ASC, "itemName");

        if (sortBy != null && !sortBy.isEmpty()) {
            String[] parts = sortBy.split(",");
            String field = parts[0];
            Sort.Direction direction = (parts.length > 1 && "desc".equalsIgnoreCase(parts[1]))
                    ? Sort.Direction.DESC : Sort.Direction.ASC;
            sort = Sort.by(direction, field);
        }
        Pageable  pageable = PageRequest.of(page, size, sort);
        Specification<CatalogItemJpa> specification = Specification.unrestricted();
        specification =specification.and(CatalogItemSpecification.filterCatalog(itemType,isActive,brandId,productLineId,categoryId,minPrice,maxPrice,vehicleBrand,vehicleModel));
        // Nhiều loại cùng lúc (OR) — VD phiếu nhập kho tìm cả phụ tùng, thiết bị, máy móc
        if (itemTypes != null && !itemTypes.isEmpty()) {
            specification = specification.and((root, q, cb) -> root.get("itemType").in(itemTypes));
        }

        // Tìm theo TỪNG TỪ thay vì cả chuỗi liền: mỗi từ phải xuất hiện ở một trong các trường.
        // Trước đây "%bugi hyundai/kia accent 1885510060%" không khớp "BUGI  HYUNDAI/KIA ACCENT 1885510060"
        // (tên trong DB có 2 dấu cách — ~100 mục như vậy), nên dán nguyên tên vào ô tìm không ra.
        // Tách từ còn cho phép gõ khác thứ tự / bỏ bớt chữ giữa.
        if (search != null && !search.isBlank()) {
            Set<String> tokens = new LinkedHashSet<>(
                    Arrays.asList(search.trim().toLowerCase(Locale.ROOT).split("\\s+")));
            for (String token : tokens) {
                String like = "%" + token + "%";
                // Bỏ dấu ngăn cách để "165/65R14", "165/65/R14", "165/65 R14", "16565r14" khớp nhau:
                // tên lốp trong kho viết không thống nhất (Kumho/Marshal "165/65/R14", Michelin/BS
                // "165/65R14"), mã phụ tùng cũng lúc có lúc không gạch ngang.
                String compact = compactSearchText(token);
                boolean useCompact = compact.length() >= 3
                        && (!compact.equals(token) || compact.chars().anyMatch(Character::isDigit));
                String compactLike = "%" + compact + "%";
                specification = specification.and((root, query, cb) -> {
                    List<Predicate> anyField = new ArrayList<>(List.of(
                            cb.like(cb.lower(root.get("itemName")), like),
                            cb.like(cb.lower(root.get("sku")), like),
                            cb.like(cb.lower(root.get("partNumber")), like),
                            cb.like(cb.lower(root.get("barcode")), like),
                            cb.like(cb.lower(root.get("compatibleCars")), like),
                            // Precomputed blob (name/sku/codes/brand/category/product line/specs) — catches
                            // matches that the individual-field LIKEs above miss, e.g. brand or category name.
                            cb.like(root.get("searchKey"), like)));
                    if (useCompact) {
                        for (String field : COMPACT_SEARCH_FIELDS) {
                            anyField.add(cb.like(stripSearchSeparators(cb, cb.lower(root.get(field))), compactLike));
                        }
                    }
                    return cb.or(anyField.toArray(new Predicate[0]));
                });
            }
        }
        // Lọc kho ở server: trước đây FE tải 500 mục mới nhất rồi lọc kho phía client, nên
        // hàng cũ hơn của kho đó bị rớt hẳn khỏi danh sách.
        if (warehouseIds != null && !warehouseIds.isEmpty()) {
            specification = specification.and((root, query, cb) -> {
                Subquery<Integer> sub = query.subquery(Integer.class);
                Root<InventoryJpa> inv = sub.from(InventoryJpa.class);
                sub.select(inv.get("itemId")).where(
                        cb.equal(inv.get("itemId"), root.get("itemId")),
                        inv.get("warehouseId").in(warehouseIds));
                return cb.exists(sub);
            });
        }
        // Chọn nhiều danh mục cùng lúc: mục thuộc BẤT KỲ danh mục nào trong danh sách
        if (categoryIds != null && !categoryIds.isEmpty()) {
            specification = specification.and((root, query, cb) -> root.get("itemCategoryId").in(categoryIds));
        }
            return catalogItemJpaRepo.findAll(specification, pageable)
                    .map(catalogItemJpaMapper::toDomain);
    }

    @Override
    public List<WarehouseDetailProjection> getWarehouseDetailsByItemIds(Set<Integer> itemIds) {
        return warehouseJpaRepo.getListOfWarehouseDetailsByItemIds(itemIds);
    }

    @Override
    public List<WarehouseDetailDto> getWarehouseDetailsByItemId(Integer itemId) {
        return warehouseJpaRepo.getListOfWarehouseDetailsByItemId(itemId);
    }

    @Override
    public List<Warehouse> getAllWarehouse() {
        return warehouseJpaRepo.findAllByIsActive(true).stream().map(warehouseJpaMapper::toDomain).toList();
    }

    @Override
    public List<Warehouse> findAllWarehouses() {
        return warehouseJpaRepo.findAll().stream().map(warehouseJpaMapper::toDomain).toList();
    }

    @Override
    public Optional<Warehouse> findById(Integer warehouseId) {
        return warehouseJpaRepo.findById(warehouseId).map(warehouseJpaMapper::toDomain);
    }

    @Override
    public Optional<Warehouse> findByParentAndType(Integer parentWarehouseId, WarehouseTypeEnum warehouseType) {
        return warehouseJpaRepo
                .findByParentWarehouseIdAndWarehouseType(parentWarehouseId, warehouseType)
                .map(warehouseJpaMapper::toDomain);
    }

    @Override
    public Warehouse save(Warehouse warehouse) {
        com.g42.platform.gms.warehouse.infrastructure.entity.WarehouseJpa jpa =
                new com.g42.platform.gms.warehouse.infrastructure.entity.WarehouseJpa();
        // Thiếu id thì JPA INSERT dòng mới -> trùng warehouse_code (UNIQUE), nên sửa/bật/tắt kho từng luôn lỗi 500
        jpa.setWarehouseId(warehouse.getWarehouseId());
        jpa.setWarehouseCode(warehouse.getWarehouseCode());
        jpa.setWarehouseName(warehouse.getWarehouseName());
        jpa.setWarehouseType(warehouse.getWarehouseType());
        jpa.setParentWarehouseId(warehouse.getParentWarehouseId());
        jpa.setAddress(warehouse.getAddress());
        jpa.setManagerStaffId(warehouse.getManagerStaffId());
        jpa.setDocPrefix(warehouse.getDocPrefix());
        jpa.setIsActive(warehouse.getIsActive());
        jpa.setCreatedAt(warehouse.getCreatedAt());
        return warehouseJpaMapper.toDomain(warehouseJpaRepo.save(jpa));
    }
}
