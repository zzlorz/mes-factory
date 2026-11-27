package com.factory.mes.dto;

import jakarta.validation.constraints.NotBlank;

public record StationPassRequest(
        @NotBlank(message = "requestId不能为空(用于幂等校验)") String requestId,
        @NotBlank(message = "SN不能为空") String sn,
        @NotBlank(message = "工位编码不能为空") String stationCode,
        @NotBlank(message = "过站结果不能为空(PASS/FAIL)") String result,
        String defectCode,
        Integer cycleMs,
        String operatorId
) {}
