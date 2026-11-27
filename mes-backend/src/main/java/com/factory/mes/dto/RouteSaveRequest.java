package com.factory.mes.dto;

import jakarta.validation.constraints.NotBlank;

public record RouteSaveRequest(
        @NotBlank String routeCode,
        @NotBlank String routeName,
        @NotBlank String productCode,
        String version,
        @NotBlank String graphJson,
        @NotBlank String stationSequence
) {}
