package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.entity.*;
import com.factory.mes.repository.*;
import com.factory.mes.security.AuthPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class QualityAnalyticsService {

    private final MesLineRepository lineRepo;
    private final MesStationRepository stationRepo;
    private final MesWorkOrderRepository woRepo;
    private final MesWipSnRepository wipRepo;
    private final MesPassLogRepository passLogRepo;
    private final MesDowntimeAndonRepository andonRepo;
    private final MesProcessRouteRepository routeRepo;
    private final MesReworkTicketRepository ticketRepo;

    public QualityAnalyticsService(
            MesLineRepository lineRepo,
            MesStationRepository stationRepo,
            MesWorkOrderRepository woRepo,
            MesWipSnRepository wipRepo,
            MesPassLogRepository passLogRepo,
            MesDowntimeAndonRepository andonRepo,
            MesProcessRouteRepository routeRepo,
            MesReworkTicketRepository ticketRepo) {
        this.lineRepo = lineRepo;
        this.stationRepo = stationRepo;
        this.woRepo = woRepo;
        this.wipRepo = wipRepo;
        this.passLogRepo = passLogRepo;
        this.andonRepo = andonRepo;
        this.routeRepo = routeRepo;
        this.ticketRepo = ticketRepo;
    }

    public Map<String, Object> getDashboard(AuthPrincipal principal) {
        List<MesLine> lines = lineRepo.findAll().stream()
                .filter(l -> principal == null || principal.canAccessLine(l.getLineCode()))
                .toList();
        Set<String> allowedLines = new HashSet<>();
        lines.forEach(l -> allowedLines.add(l.getLineCode()));

        List<MesStation> stations = stationRepo.findAllByOrderByLineCodeAscPosXAsc().stream()
                .filter(s -> allowedLines.contains(s.getLineCode()))
                .toList();
        List<MesWorkOrder> workOrders = woRepo.findAllByOrderByIdDesc().stream()
                .filter(w -> allowedLines.contains(w.getLineCode()))
                .toList();
        Map<String, String> woLineMap = new HashMap<>();
        workOrders.forEach(w -> woLineMap.put(w.getWoNo(), w.getLineCode()));

        List<MesWipSn> allWips = wipRepo.findAll().stream()
                .filter(w -> allowedLines.contains(woLineMap.getOrDefault(w.getWoNo(), "NONE")))
                .toList();
        List<MesPassLog> allLogs = passLogRepo.findAll().stream()
                .filter(l -> allowedLines.contains(woLineMap.getOrDefault(l.getWoNo(), "NONE")))
                .toList();
        List<MesDowntimeAndon> andons = andonRepo.findTop50ByOrderByIdDesc().stream()
                .filter(a -> allowedLines.contains(a.getLineCode()))
                .toList();
        List<MesReworkTicket> tickets = ticketRepo.findTop50ByOrderByIdDesc().stream()
                .filter(t -> allowedLines.contains(t.getLineCode()))
                .toList();

        int totalOutput = workOrders.stream().mapToInt(MesWorkOrder::getCompletedQty).sum();
        int totalNg = workOrders.stream().mapToInt(MesWorkOrder::getNgQty).sum();
        long scrapCount = allWips.stream().filter(w -> "SCRAP".equals(w.getState()) || "1".equals(w.getScrapFlag())).count();
        long ngHoldCount = allWips.stream().filter(w -> "NG_HOLD".equals(w.getState())).count();

        double fpyPercent = (totalOutput + totalNg) == 0 ? 100.0
                : Math.round((totalOutput * 10000.0) / (totalOutput + totalNg)) / 100.0;
        long totalUnits = totalOutput + totalNg;
        long ppm = totalUnits == 0 ? 0L : Math.round((totalNg * 1_000_000.0) / totalUnits);

        long runningStations = stations.stream().filter(s -> "RUNNING".equals(s.getStatus())).count();
        double availability = stations.isEmpty() ? 1.0 : ((double) runningStations / stations.size());
        double oeePercent = Math.round(availability * 0.92 * (fpyPercent / 100.0) * 1000.0) / 10.0;
        long totalDowntimeMin = Math.round(andons.stream().mapToInt(MesDowntimeAndon::getDurationSec).sum() / 60.0);
        long pendingTicketCount = tickets.stream().filter(t -> "PENDING".equals(t.getTicketStatus())).count();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("fpyPercent", fpyPercent);
        summary.put("oeePercent", oeePercent);
        summary.put("totalOutput", totalOutput);
        summary.put("totalNg", totalNg);
        summary.put("scrapCount", scrapCount);
        summary.put("ngHoldCount", ngHoldCount);
        summary.put("ppm", ppm);
        summary.put("totalDowntimeMin", totalDowntimeMin);
        summary.put("pendingTicketCount", pendingTicketCount);

        // 各产线 OEE & FPY 对标
        List<Map<String, Object>> lineMetrics = new ArrayList<>();
        for (MesLine line : lines) {
            List<MesStation> ls = stations.stream().filter(s -> line.getLineCode().equals(s.getLineCode())).toList();
            List<MesWorkOrder> lwo = workOrders.stream().filter(w -> line.getLineCode().equals(w.getLineCode())).toList();
            int ok = lwo.stream().mapToInt(MesWorkOrder::getCompletedQty).sum();
            int ng = lwo.stream().mapToInt(MesWorkOrder::getNgQty).sum();
            long sc = allWips.stream()
                    .filter(w -> line.getLineCode().equals(woLineMap.get(w.getWoNo())))
                    .filter(w -> "SCRAP".equals(w.getState()) || "1".equals(w.getScrapFlag()))
                    .count();
            long runCnt = ls.stream().filter(s -> "RUNNING".equals(s.getStatus())).count();
            double lineFpy = (ok + ng) == 0 ? 100.0 : Math.round((ok * 10000.0) / (ok + ng)) / 100.0;
            double lineAvail = ls.isEmpty() ? 0.0 : ((double) runCnt / ls.size());
            double lineOee = Math.round(lineAvail * 0.92 * (lineFpy / 100.0) * 1000.0) / 10.0;
            long dtMin = Math.round(andons.stream()
                    .filter(a -> line.getLineCode().equals(a.getLineCode()))
                    .mapToInt(MesDowntimeAndon::getDurationSec).sum() / 60.0);

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("lineCode", line.getLineCode());
            m.put("lineName", line.getLineName());
            m.put("oeeTarget", line.getOeeTarget());
            m.put("oeeActual", lineOee);
            m.put("fpyActual", lineFpy);
            m.put("completedQty", ok);
            m.put("ngQty", ng);
            m.put("scrapQty", sc);
            m.put("downtimeMin", dtMin);
            lineMetrics.add(m);
        }

        // 近7天日良率与产出趋势（真实过站流水聚合）
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> dailyTrend = new ArrayList<>();
        for (int offset = 6; offset >= 0; offset--) {
            LocalDate day = today.minusDays(offset);
            long pass = allLogs.stream()
                    .filter(l -> l.getCreatedAt() != null && l.getCreatedAt().toLocalDate().equals(day))
                    .filter(l -> "PASS".equals(l.getResult()))
                    .count();
            long fail = allLogs.stream()
                    .filter(l -> l.getCreatedAt() != null && l.getCreatedAt().toLocalDate().equals(day))
                    .filter(l -> "FAIL".equals(l.getResult()) || "SCRAP".equals(l.getToState()))
                    .count();
            double fpy = (pass + fail) == 0 ? 100.0 : Math.round((pass * 10000.0) / (pass + fail)) / 100.0;
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("date", day.toString().substring(5));
            d.put("passCount", pass);
            d.put("failCount", fail);
            d.put("fpyPercent", fpy);
            dailyTrend.add(d);
        }

        // 缺陷代码 Pareto 统计
        Map<String, Long> defectCounts = new LinkedHashMap<>();
        for (MesPassLog log : allLogs) {
            if ("FAIL".equals(log.getResult()) && log.getDefectCode() != null && !log.getDefectCode().isBlank()) {
                defectCounts.merge(log.getDefectCode(), 1L, Long::sum);
            }
        }
        long totalDefectEvents = defectCounts.values().stream().mapToLong(Long::longValue).sum();
        List<Map<String, Object>> defectPareto = defectCounts.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(8)
                .map(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("defectCode", e.getKey());
                    item.put("count", e.getValue());
                    item.put("percent", totalDefectEvents == 0 ? 0.0 : Math.round((e.getValue() * 1000.0) / totalDefectEvents) / 10.0);
                    return item;
                })
                .toList();

        // 停机类型耗时 Pareto
        Map<String, int[]> dtBuckets = new LinkedHashMap<>();
        for (MesDowntimeAndon a : andons) {
            int[] pair = dtBuckets.computeIfAbsent(a.getDownType(), k -> new int[]{0, 0});
            pair[0] += 1;
            pair[1] += a.getDurationSec();
        }
        List<Map<String, Object>> downtimePareto = dtBuckets.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue()[1], a.getValue()[1]))
                .map(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("downType", e.getKey());
                    item.put("count", e.getValue()[0]);
                    item.put("durationMin", Math.round((e.getValue()[1] / 60.0) * 10.0) / 10.0);
                    return item;
                })
                .toList();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("summary", summary);
        data.put("lineMetrics", lineMetrics);
        data.put("dailyTrend", dailyTrend);
        data.put("defectPareto", defectPareto);
        data.put("downtimePareto", downtimePareto);
        data.put("ngHoldWips", allWips.stream().filter(w -> "NG_HOLD".equals(w.getState())).toList());
        data.put("tickets", tickets);
        return data;
    }

    public List<MesReworkTicket> listTickets(AuthPrincipal principal) {
        List<MesReworkTicket> all = ticketRepo.findTop50ByOrderByIdDesc();
        if (principal == null || "ALL".equalsIgnoreCase(principal.lineScope())) {
            return all;
        }
        return all.stream().filter(t -> principal.canAccessLine(t.getLineCode())).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public MesWipSn reworkDisposition(String sn, String targetStation, String remark, String operatorId) {
        MesWipSn wip = wipRepo.findBySnForUpdate(sn)
                .orElseThrow(() -> new MesBizException("SN_NOT_FOUND", "未找到产品 SN: " + sn));
        if (!"NG_HOLD".equals(wip.getState())) {
            throw new MesBizException("INVALID_STATE", "仅处于 NG_HOLD 隔离状态的 SN 可执行返修处置");
        }
        MesWorkOrder wo = woRepo.findByWoNo(wip.getWoNo())
                .orElseThrow(() -> new MesBizException("WO_NOT_FOUND", "关联工单不存在: " + wip.getWoNo()));

        String nextStation = wip.getNextStation() != null ? wip.getNextStation() : wip.getCurrentStation();
        if (targetStation != null && !targetStation.isBlank()) {
            String desired = targetStation.trim();
            MesProcessRoute route = routeRepo.findByRouteCode(wip.getRouteCode()).orElse(null);
            if (route != null && route.getStationSequence() != null) {
                List<String> steps = Arrays.stream(route.getStationSequence().split(","))
                        .map(String::trim).toList();
                if (!steps.contains(desired)) {
                    throw new MesBizException("STATION_NOT_IN_ROUTE", "目标返修工位 [" + desired + "] 不在该SN所属工艺路线中");
                }
            }
            nextStation = desired;
        }

        String fromState = wip.getState();
        wip.setState("IN_PROCESS");
        wip.setNextStation(nextStation);
        wip.setLastResult("REWORK");
        wip.setReworkCount((wip.getReworkCount() != null ? wip.getReworkCount() : 0) + 1);
        wip.setUpdatedAt(LocalDateTime.now());
        wipRepo.save(wip);

        MesPassLog log = new MesPassLog();
        log.setRequestId("RWK-" + UUID.randomUUID().toString().substring(0, 12));
        log.setSn(wip.getSn());
        log.setWoNo(wo.getWoNo());
        log.setStationCode(nextStation);
        log.setFromState(fromState);
        log.setToState("IN_PROCESS");
        log.setResult("PASS");
        log.setDefectCode("REWORK_RELEASE");
        log.setCycleMs(0);
        log.setOperatorId(operatorId);
        passLogRepo.save(log);

        closeOrCreateTicket(wip, wo.getLineCode(), nextStation, "REWORK", "RELEASED",
                (remark != null && !remark.isBlank()) ? remark.trim() : "QE核准返修放行至 " + nextStation,
                operatorId);
        return wip;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesWipSn scrapWip(String sn, String reason, String operatorId) {
        MesWipSn wip = wipRepo.findBySnForUpdate(sn)
                .orElseThrow(() -> new MesBizException("SN_NOT_FOUND", "未找到产品 SN: " + sn));
        if ("DONE".equals(wip.getState())) {
            throw new MesBizException("WIP_ALREADY_DONE", "已完工产品不允许直接标记为在线报废");
        }
        if ("SCRAP".equals(wip.getState()) || "1".equals(wip.getScrapFlag())) {
            throw new MesBizException("ALREADY_SCRAPPED", "SN " + sn + " 已报废，请勿重复操作");
        }
        MesWorkOrder wo = woRepo.findByWoNo(wip.getWoNo())
                .orElseThrow(() -> new MesBizException("WO_NOT_FOUND", "关联工单不存在: " + wip.getWoNo()));

        String fromState = wip.getState();
        String finalReason = (reason != null && !reason.isBlank()) ? reason.trim() : "质量判定不可返修直接报废";
        String stationCode = wip.getCurrentStation() != null ? wip.getCurrentStation() : wip.getNextStation();

        wip.setState("SCRAP");
        wip.setScrapFlag("1");
        wip.setScrapReason(finalReason);
        wip.setLastResult("FAIL");
        wip.setFinishFlag("1");
        wip.setOkFlag("1");
        wip.setNextStation(null);
        wip.setUpdatedAt(LocalDateTime.now());
        wipRepo.save(wip);

        // 若此前是从 IN_PROCESS/INIT 直接报废，计入工单 NG 统计；NG_HOLD 在 fail 过站时已计过 ngQty 则不重复累加
        if (!"NG_HOLD".equals(fromState)) {
            wo.setNgQty(wo.getNgQty() + 1);
            wo.setUpdatedAt(LocalDateTime.now());
            woRepo.save(wo);
        }

        MesPassLog log = new MesPassLog();
        log.setRequestId("SCRAP-" + UUID.randomUUID().toString().substring(0, 10));
        log.setSn(wip.getSn());
        log.setWoNo(wo.getWoNo());
        log.setStationCode(stationCode != null ? stationCode : "QC-HOLD");
        log.setFromState(fromState);
        log.setToState("SCRAP");
        log.setResult("FAIL");
        log.setDefectCode("SCRAP_CONFIRMED");
        log.setCycleMs(0);
        log.setOperatorId(operatorId);
        passLogRepo.save(log);

        closeOrCreateTicket(wip, wo.getLineCode(), stationCode != null ? stationCode : "QC-HOLD",
                "SCRAP", "SCRAPPED", finalReason, operatorId);
        return wip;
    }

    private void closeOrCreateTicket(
            MesWipSn wip,
            String lineCode,
            String stationCode,
            String disposition,
            String ticketStatus,
            String remark,
            String operatorId) {
        MesReworkTicket ticket = ticketRepo.findFirstBySnAndTicketStatusOrderByIdDesc(wip.getSn(), "PENDING")
                .orElseGet(() -> {
                    MesReworkTicket t = new MesReworkTicket();
                    t.setSn(wip.getSn());
                    t.setWoNo(wip.getWoNo());
                    t.setLineCode(lineCode);
                    t.setStationCode(stationCode);
                    t.setDefectCode("NG_HOLD");
                    t.setDefectDesc("质量复检待处置项");
                    t.setCreatedBy(operatorId);
                    t.setCreatedAt(LocalDateTime.now());
                    return t;
                });
        ticket.setDisposition(disposition);
        ticket.setTicketStatus(ticketStatus);
        ticket.setClosedBy(operatorId);
        ticket.setClosedAt(LocalDateTime.now());
        ticket.setRemark(remark);
        ticketRepo.save(ticket);
    }
}
