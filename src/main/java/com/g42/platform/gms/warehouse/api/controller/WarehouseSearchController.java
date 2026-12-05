package com.g42.platform.gms.warehouse.api.controller;

import com.g42.platform.gms.booking_management.api.dto.confirmed.BookedRespond;
import com.g42.platform.gms.booking_management.domain.enums.BookingEnum;
import com.g42.platform.gms.common.dto.ApiResponse;
import com.g42.platform.gms.common.dto.ApiResponses;
import com.g42.platform.gms.warehouse.api.dto.*;
import com.g42.platform.gms.warehouse.api.mapper.CatalogDtoMapper;
import com.g42.platform.gms.warehouse.app.service.catalog.CatalogItemService;
import com.g42.platform.gms.warehouse.app.service.catalog.WarehouseService;
import com.g42.platform.gms.warehouse.domain.entity.CatalogItem;
import com.g42.platform.gms.warehouse.domain.enums.CatalogItemType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/warehouse/search")
public class WarehouseSearchController {
    @Autowired
    private WarehouseService warehouseService;
    @Autowired
    private CatalogItemService catalogItemService;
    @Autowired
    private CatalogDtoMapper catalogDtoMapper;
    @GetMapping("/catalog-items")
    public ResponseEntity<ApiResponse<Page<CatalogSummaryDto>>> getAllItems(@RequestParam(defaultValue = "0") int page,
                                                                            @RequestParam(defaultValue = "10") int size,
                                                                            @RequestParam(required = false) String search,
                                                                            @RequestParam(required = false) CatalogItemType itemType,
                                                                            @RequestParam(required = false) Boolean isActive,
                                                                            @RequestParam(required = false) Integer brand,
                                                                            @RequestParam(required = false) Integer productLine,
                                                                            @RequestParam(required = false) String categoryCode,
                                                                            @RequestParam(required = false) BigDecimal minPrice,
                                                                            @RequestParam(required = false) BigDecimal maxPrice,
                                                                            @RequestParam(required = false) String sortBy,
                                                                            @RequestParam(required = false) String vehicleBrand,
                                                                            @RequestParam(required = false) String vehicleModel,
                                                                            // Lọc nhiều danh mục cùng lúc (OR), VD categoryIds=3,7
                                                                            @RequestParam(required = false) List<Integer> categoryIds,
                                                                            // Lọc nhiều loại cùng lúc (OR), VD itemTypes=PART,EQUIPMENT,MACHINERY
                                                                            @RequestParam(required = false) List<CatalogItemType> itemTypes
                                                                            ){
        Page<CatalogSummaryDto> apiResponse = warehouseService.getListItems
                (page,size,itemType,isActive,search,brand,productLine,categoryCode,minPrice,maxPrice,sortBy,vehicleBrand,vehicleModel,categoryIds,itemTypes);
        return ResponseEntity.ok(ApiResponses.success(apiResponse));
    }
    @GetMapping("/catalog-items-detail")
    public ResponseEntity<ApiResponse<Page<CatalogWarehouseDto>>> getAllItemsDetail(@RequestParam(defaultValue = "0") int page,
                                                                                    @RequestParam(defaultValue = "10") int size,
                                                                                    @RequestParam(required = false) String search,
                                                                                    @RequestParam(required = false) CatalogItemType itemType,
                                                                                    @RequestParam(required = false) Boolean isActive,
                                                                                    @RequestParam(required = false) Integer brand,
                                                                                    @RequestParam(required = false) Integer productLine,
                                                                                    @RequestParam(required = false) String categoryCode,
                                                                                    @RequestParam(required = false) BigDecimal minPrice,
                                                                                    @RequestParam(required = false) BigDecimal maxPrice,
                                                                                    @RequestParam(required = false) String sortBy,
                                                                                    @RequestParam(required = false) String vehicleBrand,
                                                                                    @RequestParam(required = false) String vehicleModel,
                                                                                    // Kho đang lọc + kho con cháu (FE tự gom cây kho), VD warehouseIds=10,16
                                                                                    @RequestParam(required = false) List<Integer> warehouseIds,
                                                                                    @RequestParam(required = false) List<Integer> categoryIds,
                                                                                    @RequestParam(required = false) List<CatalogItemType> itemTypes
    ){
        Page<CatalogWarehouseDto> apiResponse = warehouseService.getListItemsDetail
                (page,size,itemType,isActive,search,brand,productLine,categoryCode,minPrice,maxPrice,sortBy,vehicleBrand,vehicleModel,warehouseIds,categoryIds,itemTypes);
        return ResponseEntity.ok(ApiResponses.success(apiResponse));
    }
    @GetMapping("/catalog-items/detail/{catalogItemId}")
    public ResponseEntity<ApiResponse<CatalogDetailDto>> getCatalogDetailById(@PathVariable Integer catalogItemId) {
        CatalogDetailDto catalogItem = catalogItemService.getCatalogDetailById(catalogItemId);
        return ResponseEntity.ok(ApiResponses.success(catalogItem));
    }
}
