package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.dto.StationPassRequest;
import com.factory.mes.dto.StationPassResponse;
import com.factory.mes.entity.MesPassLog;
import com.factory.mes.entity.MesProcessRoute;
import com.factory.mes.entity.MesStation;
import com.factory.mes.entity.MesWipSn;
import com.factory.mes.entity.MesWorkOrder;
import com.factory.mes.repository.MesPassLogRepository;
import com.factory.mes.repository.MesProcessRouteRepository;
import com.factory.mes.repository.MesStationRepository;
import com.factory.mes.repository.MesWipSnRepository;
import com.factory.mes.repository.MesWorkOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class WipStateMachineService {

    private final MesWipSnRepository wipSnRepository;
    private final MesWorkOrderRepository workOrderRepository;
    private final MesProcessRouteRepository routeRepository;
    private final MesStationRepository stationRepository;
    private final MesPassLogRepository passLogRepository;

    public WipStateMachineService(
            MesWipSnRepository wipSnRepository,
            MesWorkOrderRepository workOrderRepository,
            MesProcessRouteRepository routeRepository,
            MesStationRepository stationRepository,
            MesPassLogRepository passLogRepository) {
        this.wipSnRepository = wipSnRepository;
        this.workOrderRepository = workOrderRepository;
        this.routeRepository = routeRepository;
        this.stationRepository = stationRepository;
        this.passLogRepository = passLogRepository;
    }

    /**
     * 幂等过站状态机：
     * 1) requestId 唯一键幂等防重（扫码枪/PLC 抖动重发安全）
     * 2) 行锁 (FOR UPDATE) + 乐观锁版本控制并发安全
     * 3) 严格校验工艺路线防跳站与状态机跃迁
     */
    @Transactional(rollbackFor = Exception.class)
    public StationPassResponse passStation(StationPassRequest req) {
        // 1. 幂等校验：如果 requestId 已处理过，直接返回历史结果
        Optional<MesPassLog> existingLog = passLogRepository.findByRequestId(req.requestId());
        if (existingLog.isPresent()) {
            MesPassLog log = existingLog.get();
            MesWipSn currentWip = wipSnRepository.findBySn(req.sn()).orElse(null);
            return new StationPassResponse(
                    true,
                    log.getRequestId(),
                    log.getSn(),
                    log.getWoNo(),
                    log.getStationCode(),
                    log.getFromState(),
                    log.getToState(),
                    currentWip != null ? currentWip.getNextStation() : null,
                    log.getResult(),
                    "幂等命中：请求已处理，直接返回原状态机结果"
            );
        }

        String normalizedResult = req.result().trim().toUpperCase();
        if (!"PASS".equals(normalizedResult) && !"FAIL".equals(normalizedResult)) {
            throw new MesBizException("INVALID_RESULT", "过站结果仅支持 PASS 或 FAIL");
        }

        // 2. 加行锁加载 WIP SN
        MesWipSn wip = wipSnRepository.findBySnForUpdate(req.sn())
                .orElseThrow(() -> new MesBizException("SN_NOT_FOUND", "未找到条码 SN: " + req.sn()));

        // 3. 校验工单状态
        MesWorkOrder wo = workOrderRepository.findByWoNo(wip.getWoNo())
                .orElseThrow(() -> new MesBizException("WO_NOT_FOUND", "关联工单不存在: " + wip.getWoNo()));
        if (!"RELEASED".equals(wo.getStatus()) && !"RUNNING".equals(wo.getStatus())) {
            throw new MesBizException("WO_INVALID_STATE", "工单状态为 " + wo.getStatus() + "，不允许过站");
        }
        if ("RELEASED".equals(wo.getStatus())) {
            wo.setStatus("RUNNING");
        }

        // 4. 校验状态机当前状态
        if ("SCRAP".equals(wip.getState()) || "1".equals(wip.getScrapFlag())) {
            throw new MesBizException("WIP_SCRAPPED", "SN " + wip.getSn() + " 已报废(SCRAP)，禁止继续过站流转");
        }
        if ("DONE".equals(wip.getState())) {
            throw new MesBizException("WIP_ALREADY_DONE", "SN " + wip.getSn() + " 已完工(DONE)，禁止重复过站");
        }
        if ("NG_HOLD".equals(wip.getState())) {
            throw new MesBizException("WIP_NG_HOLD", "SN " + wip.getSn() + " 处于不良挂起(NG_HOLD)状态，请先执行返修放行");
        }

        // 5. 防跳站/防错站校验
        if (wip.getNextStation() == null || !wip.getNextStation().equals(req.stationCode())) {
            throw new MesBizException(
                    "ROUTE_SEQUENCE_ERROR",
                    "防跳站拦截：SN 当前期望工位为 [" + wip.getNextStation() + "]，实际扫描工位为 [" + req.stationCode() + "]"
            );
        }

        // 6. 解析工艺路线顺序
        MesProcessRoute route = routeRepository.findByRouteCode(wip.getRouteCode())
                .orElseThrow(() -> new MesBizException("ROUTE_NOT_FOUND", "工艺路线不存在: " + wip.getRouteCode()));
        List<String> steps = Arrays.stream(route.getStationSequence().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        int idx = steps.indexOf(req.stationCode());
        if (idx < 0) {
            throw new MesBizException("STATION_NOT_IN_ROUTE", "工位 " + req.stationCode() + " 不在工艺路线中");
        }

        String fromState = wip.getState();
        String toState;
        String nextStation;

        if ("PASS".equals(normalizedResult)) {
            if (idx == steps.size() - 1) {
                toState = "DONE";
                nextStation = null;
                wo.setCompletedQty(wo.getCompletedQty() + 1);
                if (wo.getCompletedQty() >= wo.getPlanQty()) {
                    wo.setStatus("COMPLETED");
                }
            } else {
                toState = "IN_PROCESS";
                nextStation = steps.get(idx + 1);
            }
        } else {
            toState = "NG_HOLD";
            nextStation = req.stationCode();
            wo.setNgQty(wo.getNgQty() + 1);
        }

        // 7. 更新工位累计节拍计数
        stationRepository.findByStationCode(req.stationCode()).ifPresent(st -> {
            st.setCycleCount(st.getCycleCount() + 1);
            st.setUpdatedAt(LocalDateTime.now());
            stationRepository.save(st);
        });

        // 8. 写入状态机与过站流水
        wip.setCurrentStation(req.stationCode());
        wip.setNextStation(nextStation);
        wip.setState(toState);
        wip.setLastResult(normalizedResult);
        wip.setUpdatedAt(LocalDateTime.now());
        wipSnRepository.save(wip);

        wo.setUpdatedAt(LocalDateTime.now());
        workOrderRepository.save(wo);

        MesPassLog log = new MesPassLog();
        log.setRequestId(req.requestId());
        log.setSn(wip.getSn());
        log.setWoNo(wo.getWoNo());
        log.setStationCode(req.stationCode());
        log.setFromState(fromState);
        log.setToState(toState);
        log.setResult(normalizedResult);
        log.setDefectCode("FAIL".equals(normalizedResult) ? (req.defectCode() != null ? req.defectCode() : "ERR-GENERIC") : null);
        log.setCycleMs(req.cycleMs() != null ? req.cycleMs() : 650);
        log.setOperatorId(req.operatorId() != null ? req.operatorId() : "SCANNER-WEB");
        passLogRepository.save(log);

        return new StationPassResponse(
                false,
                req.requestId(),
                wip.getSn(),
                wo.getWoNo(),
                req.stationCode(),
                fromState,
                toState,
                nextStation,
                normalizedResult,
                "PASS".equals(normalizedResult)
                        ? ("DONE".equals(toState) ? "末道工序过站成功，产品已完工(DONE)" : "过站成功，流转至下一工位: " + nextStation)
                        : "不良拦截：SN 已挂起为 NG_HOLD，等待返修放行"
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public MesWipSn reworkRelease(String sn, String operatorId) {
        MesWipSn wip = wipSnRepository.findBySnForUpdate(sn)
                .orElseThrow(() -> new MesBizException("SN_NOT_FOUND", "未找到 SN: " + sn));
        if (!"NG_HOLD".equals(wip.getState())) {
            throw new MesBizException("INVALID_STATE", "仅 NG_HOLD 状态的 SN 可执行返修放行");
        }
        String fromState = wip.getState();
        wip.setState("IN_PROCESS");
        wip.setLastResult("REWORK");
        wip.setUpdatedAt(LocalDateTime.now());
        wipSnRepository.save(wip);

        MesPassLog log = new MesPassLog();
        log.setRequestId("REWORK-" + UUID.randomUUID().toString().substring(0, 12));
        log.setSn(wip.getSn());
        log.setWoNo(wip.getWoNo());
        log.setStationCode(wip.getNextStation() != null ? wip.getNextStation() : wip.getCurrentStation());
        log.setFromState(fromState);
        log.setToState("IN_PROCESS");
        log.setResult("PASS");
        log.setDefectCode("REWORK_RELEASE");
        log.setCycleMs(0);
        log.setOperatorId(operatorId != null ? operatorId : "QA-ENGINEER");
        passLogRepository.save(log);

        return wip;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<MesWipSn> batchGenerateSn(String woNo, int count) {
        if (count < 1 || count > 100) {
            throw new MesBizException("INVALID_COUNT", "单次生成 SN 数量需在 1 ~ 100 之间");
        }
        MesWorkOrder wo = workOrderRepository.findByWoNo(woNo)
                .orElseThrow(() -> new MesBizException("WO_NOT_FOUND", "工单不存在: " + woNo));
        MesProcessRoute route = routeRepository.findByRouteCode(wo.getRouteCode())
                .orElseThrow(() -> new MesBizException("ROUTE_NOT_FOUND", "工艺路线不存在: " + wo.getRouteCode()));

        String firstStation = Arrays.stream(route.getStationSequence().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .findFirst()
                .orElseThrow(() -> new MesBizException("EMPTY_ROUTE", "工艺路线无有效工位"));

        int existingCount = wipSnRepository.findByWoNoOrderByIdDesc(woNo).size();
        String prefix = "SN-" + woNo.replace("WO-", "") + "-";
        List<MesWipSn> created = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String snCode = prefix + String.format("%04d", existingCount + i);
            if (wipSnRepository.findBySn(snCode).isPresent()) {
                snCode = prefix + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            }
            MesWipSn sn = new MesWipSn();
            sn.setSn(snCode);
            sn.setWoNo(woNo);
            sn.setRouteCode(wo.getRouteCode());
            sn.setCurrentStation(null);
            sn.setNextStation(firstStation);
            sn.setState("INIT");
            sn.setLastResult("PASS");
            sn.setUpdatedAt(LocalDateTime.now());
            created.add(wipSnRepository.save(sn));
        }
        return created;
    }

    public List<MesWipSn> listRecentWip() {
        return wipSnRepository.findTop50ByOrderByUpdatedAtDesc();
    }

    public List<MesPassLog> getSnTrace(String sn) {
        return passLogRepository.findBySnOrderByIdDesc(sn);
    }

    public List<MesPassLog> listRecentLogs() {
        return passLogRepository.findTop30ByOrderByIdDesc();
    }
}
