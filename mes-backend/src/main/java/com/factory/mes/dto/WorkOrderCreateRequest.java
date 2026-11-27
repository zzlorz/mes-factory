package com.factory.mes.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record WorkOrderCreateRequest(
        @NotBlank String woNo,
        @NotBlank String productCode,
        @NotBlank String productName,
        @NotBlank String lineCode,
        @NotBlank String routeCode,
        @NotNull @Min(1) Integer planQty,
        Long recipeProjectId,
        String clearFlag,
        Integer sortOrder
) {}
