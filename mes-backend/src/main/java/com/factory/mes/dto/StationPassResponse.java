package com.factory.mes.dto;

public record StationPassResponse(
        boolean idempotentHit,
        String requestId,
        String sn,
        String woNo,
        String stationCode,
        String fromState,
        String toState,
        String nextStation,
        String result,
        String message
) {}
