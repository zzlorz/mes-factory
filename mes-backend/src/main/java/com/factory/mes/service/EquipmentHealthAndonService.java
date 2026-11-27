package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.entity.MesAlarmCode;
import com.factory.mes.entity.MesDowntimeAndon;
import com.factory.mes.entity.MesStation;
import com.factory.mes.entity.MesToolingAsset;
import com.factory.mes.repository.MesAlarmCodeRepository;
import com.factory.mes.repository.MesDowntimeAndonRepository;
import com.factory.mes.repository.MesStationRepository;
import com.factory.mes.repository.MesToolingAssetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class EquipmentHealthAndonService {

    private final MesToolingAssetRepository toolingRepo;
    private final MesAlarmCodeRepository alarmCodeRepo;
    private final MesDowntimeAndonRepository andonRepo;
    private final MesStationRepository stationRepo;

    public EquipmentHealthAndonService(
            MesToolingAssetRepository toolingRepo,
            MesAlarmCodeRepository alarmCodeRepo,
            MesDowntimeAndonRepository andonRepo,
            MesStationRepository stationRepo) {
        this.toolingRepo = toolingRepo;
        this.alarmCodeRepo = alarmCodeRepo;
        this.andonRepo = andonRepo;
        this.stationRepo = stationRepo;
    }

    public List<MesToolingAsset> listToolings() {
        return toolingRepo.findAllByOrderByLineCodeAscStationCodeAscToolCodeAsc();
    }

    public MesToolingAsset requireTooling(String toolCode) {
        return toolingRepo.findByToolCode(toolCode)
                .orElseThrow(() -> new MesBizException("TOOL_NOT_FOUND", "工装台账不存在: " + toolCode));
    }

    public List<MesAlarmCode> listAlarmCodes() {
        return alarmCodeRepo.findAllByOrderByAlarmCodeAsc();
    }

    public List<MesDowntimeAndon> listAndonRecords() {
        return andonRepo.findTop50ByOrderByIdDesc();
    }

    public MesDowntimeAndon requireAndon(Long id) {
        return andonRepo.findById(id)
                .orElseThrow(() -> new MesBizException("ANDON_NOT_FOUND", "停机Andon工单不存在: " + id));
    }

    @Transactional(rollbackFor = Exception.class)
    public MesToolingAsset incrementUsage(String toolCode, int cycles, String operatorId) {
        if (cycles < 1 || cycles > 10000) {
            throw new MesBizException("INVALID_CYCLES", "累计次数需在 1 ~ 10000 之间");
        }
        MesToolingAsset tool = requireTooling(toolCode);
        String prevHealth = tool.getHealthStatus();
        tool.setNowTimes(tool.getNowTimes() + cycles);
        tool.setHealthStatus(evaluateHealthStatus(tool));
        tool.setUpdatedAt(LocalDateTime.now());
        tool = toolingRepo.save(tool);

        if ("EXPIRED".equals(tool.getHealthStatus()) && !"EXPIRED".equals(prevHealth)) {
            triggerSystemAndonIfAbsent(
                    tool.getLineCode(),
                    tool.getStationCode(),
                    "ALM-305",
                    "TOOLING",
                    "工装 [" + tool.getToolCode() + "] 累计次数 " + tool.getNowTimes() + "/" + tool.getMaxTimes() + " 已超寿命阈值，需停机更换",
                    operatorId
            );
        }
        return tool;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesToolingAsset replaceTooling(String toolCode, String newSnNo, Integer newMaxTimes, String operatorId) {
        if (newSnNo == null || newSnNo.isBlank()) {
            throw new MesBizException("INVALID_SN", "请输入更换后的新工装序列号");
        }
        MesToolingAsset tool = requireTooling(toolCode);
        tool.setSnNo(newSnNo.trim());
        tool.setNowTimes(0);
        if (newMaxTimes != null && newMaxTimes >= 100) {
            tool.setMaxTimes(newMaxTimes);
        }
        LocalDate today = LocalDate.now();
        tool.setInstallDate(today);
        tool.setExpireDate(today.plusDays(180));
        tool.setHealthStatus("HEALTHY");
        tool.setUpdatedAt(LocalDateTime.now());
        tool = toolingRepo.save(tool);

        // 更换新工装后自动关闭该工位尚未解决的 ALM-305 工装超期停机单
        List<MesDowntimeAndon> pending = andonRepo.findByStationCodeAndAndonStatusNot(tool.getStationCode(), "RESOLVED");
        for (MesDowntimeAndon ticket : pending) {
            if ("ALM-305".equals(ticket.getAlarmCode())) {
                resolveTicketEntity(ticket, "已更换工装序列号为 " + tool.getSnNo() + " 并清零寿命计数", operatorId);
            }
        }
        restoreStationIfClean(tool.getStationCode());
        return tool;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesDowntimeAndon triggerAndon(
            String lineCode,
            String stationCode,
            String alarmCode,
            String downType,
            String downReason,
            String reportedBy) {
        MesStation station = stationRepo.findByStationCode(stationCode)
                .orElseThrow(() -> new MesBizException("STATION_NOT_FOUND", "工位不存在: " + stationCode));
        String targetLine = (lineCode != null && !lineCode.isBlank()) ? lineCode.trim() : station.getLineCode();
        MesAlarmCode codeMeta = alarmCodeRepo.findByAlarmCode(alarmCode).orElse(null);

        MesDowntimeAndon ticket = new MesDowntimeAndon();
        ticket.setLineCode(targetLine);
        ticket.setStationCode(station.getStationCode());
        ticket.setAlarmCode(alarmCode != null && !alarmCode.isBlank() ? alarmCode.trim() : "ALM-CUSTOM");
        ticket.setAlarmName(codeMeta != null ? codeMeta.getAlarmName() : "现场异常停机呼救");
        ticket.setDownType(downType != null && !downType.isBlank() ? downType.trim().toUpperCase() : "EQUIPMENT");
        ticket.setDownReason(downReason != null && !downReason.isBlank() ? downReason.trim() : ticket.getAlarmName());
        ticket.setStartTime(LocalDateTime.now());
        ticket.setDurationSec(0);
        ticket.setAndonStatus("OPEN");
        ticket.setReportedBy(reportedBy);
        ticket = andonRepo.save(ticket);

        String nextStationStatus = (codeMeta != null && "INFO".equalsIgnoreCase(codeMeta.getSeverity())) ? "IDLE" : "ALARM";
        station.setStatus(nextStationStatus);
        station.setUpdatedAt(LocalDateTime.now());
        stationRepo.save(station);
        return ticket;
    }

    @Transactional(rollbackFor = Exception.class)
    public void triggerSystemAndonIfAbsent(
            String lineCode,
            String stationCode,
            String alarmCode,
            String downType,
            String downReason,
            String reportedBy) {
        boolean alreadyOpen = andonRepo.findByStationCodeAndAndonStatusNot(stationCode, "RESOLVED")
                .stream()
                .anyMatch(a -> alarmCode.equals(a.getAlarmCode()));
        if (!alreadyOpen) {
            triggerAndon(lineCode, stationCode, alarmCode, downType, downReason, reportedBy);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public MesDowntimeAndon ackAndon(Long id, String operatorId) {
        MesDowntimeAndon ticket = requireAndon(id);
        if ("RESOLVED".equals(ticket.getAndonStatus())) {
            throw new MesBizException("ANDON_CLOSED", "该停机单已关闭，无需重复响应");
        }
        ticket.setAndonStatus("ACK");
        if (ticket.getSolutionNote() == null || ticket.getSolutionNote().isBlank()) {
            ticket.setSolutionNote("维护人员 [" + operatorId + "] 已响应到场排查");
        }
        return andonRepo.save(ticket);
    }

    @Transactional(rollbackFor = Exception.class)
    public MesDowntimeAndon resolveAndon(Long id, String solutionNote, String operatorId) {
        MesDowntimeAndon ticket = requireAndon(id);
        if ("RESOLVED".equals(ticket.getAndonStatus())) {
            throw new MesBizException("ANDON_CLOSED", "该停机单已关闭");
        }
        MesDowntimeAndon saved = resolveTicketEntity(
                ticket,
                (solutionNote != null && !solutionNote.isBlank()) ? solutionNote.trim() : "现场排查恢复正常运行",
                operatorId
        );
        restoreStationIfClean(ticket.getStationCode());
        return saved;
    }

    private MesDowntimeAndon resolveTicketEntity(MesDowntimeAndon ticket, String note, String resolvedBy) {
        LocalDateTime now = LocalDateTime.now();
        long seconds = ticket.getStartTime() != null ? Math.max(1L, Duration.between(ticket.getStartTime(), now).getSeconds()) : 0L;
        ticket.setEndTime(now);
        ticket.setDurationSec((int) Math.min(Integer.MAX_VALUE, seconds));
        ticket.setAndonStatus("RESOLVED");
        ticket.setSolutionNote(note);
        ticket.setResolvedBy(resolvedBy);
        return andonRepo.save(ticket);
    }

    private void restoreStationIfClean(String stationCode) {
        List<MesDowntimeAndon> remaining = andonRepo.findByStationCodeAndAndonStatusNot(stationCode, "RESOLVED");
        if (remaining.isEmpty()) {
            stationRepo.findByStationCode(stationCode).ifPresent(st -> {
                if ("ALARM".equals(st.getStatus()) || "IDLE".equals(st.getStatus())) {
                    st.setStatus("RUNNING");
                    st.setUpdatedAt(LocalDateTime.now());
                    stationRepo.save(st);
                }
            });
        }
    }

    private String evaluateHealthStatus(MesToolingAsset t) {
        LocalDate today = LocalDate.now();
        if (t.getNowTimes() >= t.getMaxTimes() || today.isAfter(t.getExpireDate())) {
            return "EXPIRED";
        }
        double usagePct = (t.getNowTimes() * 100.0) / Math.max(1, t.getMaxTimes());
        if (usagePct >= t.getWarnRatioPercent() || !t.getExpireDate().isAfter(today.plusDays(7))) {
            return "ADVENT";
        }
        return "HEALTHY";
    }
}
