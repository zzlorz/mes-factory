package com.factory.mes.service;

import com.factory.mes.entity.MesStation;
import com.factory.mes.entity.MesTelemetrySample;
import com.factory.mes.repository.MesStationRepository;
import com.factory.mes.repository.MesTelemetrySampleRepository;
import com.factory.mes.websocket.TelemetryWebSocketHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class EdgeTelemetryService {

    private final MesStationRepository stationRepository;
    private final MesTelemetrySampleRepository sampleRepository;
    private final TelemetryWebSocketHandler wsHandler;
    private final ObjectMapper objectMapper;

    private final AtomicBoolean gatewayOffline = new AtomicBoolean(false);
    private final ConcurrentLinkedDeque<MesTelemetrySample> storeAndForwardQueue = new ConcurrentLinkedDeque<>();
    private volatile long lastFlushCount = 0;

    public EdgeTelemetryService(
            MesStationRepository stationRepository,
            MesTelemetrySampleRepository sampleRepository,
            TelemetryWebSocketHandler wsHandler,
            ObjectMapper objectMapper) {
        this.stationRepository = stationRepository;
        this.sampleRepository = sampleRepository;
        this.wsHandler = wsHandler;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedRate = 2000)
    public void emitEdgeTelemetry() {
        List<MesStation> stations = stationRepository.findAllByOrderByLineCodeAscPosXAsc();
        if (stations.isEmpty()) {
            return;
        }
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        List<Map<String, Object>> stationSnapshots = new ArrayList<>();

        for (MesStation st : stations) {
            double baseTemp = st.getCurrentTemp() != null ? st.getCurrentTemp().doubleValue() : 30.0;
            double baseTorque = st.getCurrentTorque() != null ? st.getCurrentTorque().doubleValue() : 1.0;

            if ("RUNNING".equals(st.getStatus())) {
                baseTemp = clamp(baseTemp + rnd.nextDouble(-0.4, 0.45), 24.0, 68.0);
                baseTorque = clamp(baseTorque + rnd.nextDouble(-0.08, 0.08), 0.3, 4.5);
            } else if ("ALARM".equals(st.getStatus())) {
                baseTemp = clamp(baseTemp + rnd.nextDouble(0.0, 0.3), 35.0, 75.0);
            }

            BigDecimal newTemp = BigDecimal.valueOf(baseTemp).setScale(2, RoundingMode.HALF_UP);
            BigDecimal newTorque = BigDecimal.valueOf(baseTorque).setScale(2, RoundingMode.HALF_UP);
            st.setCurrentTemp(newTemp);
            st.setCurrentTorque(newTorque);

            Map<String, Object> snap = new LinkedHashMap<>();
            snap.put("stationCode", st.getStationCode());
            snap.put("status", st.getStatus());
            snap.put("protocolType", st.getProtocolType());
            snap.put("temp", newTemp);
            snap.put("torque", newTorque);
            snap.put("cycleCount", st.getCycleCount());
            stationSnapshots.add(snap);

            // 模拟边缘采集点落库或进入 Store-and-Forward 断网缓存队列
            if ("ST-SMT-02".equals(st.getStationCode()) || "ST-ICT-04".equals(st.getStationCode())) {
                MesTelemetrySample sample = new MesTelemetrySample();
                sample.setStationCode(st.getStationCode());
                sample.setMetricName("TEMP");
                sample.setMetricValue(newTemp);
                sample.setUnit("℃");
                sample.setQuality("ALARM".equals(st.getStatus()) ? "UNCERTAIN" : "GOOD");
                sample.setSourceMode(gatewayOffline.get() ? "STORE_FWD" : "REALTIME");
                sample.setSampledAt(LocalDateTime.now());

                if (gatewayOffline.get()) {
                    if (storeAndForwardQueue.size() < 500) {
                        storeAndForwardQueue.addLast(sample);
                    }
                } else {
                    sampleRepository.save(sample);
                }
            }
        }

        if (!gatewayOffline.get()) {
            stationRepository.saveAll(stations);
        }

        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("type", "TELEMETRY_TICK");
        frame.put("timestamp", LocalDateTime.now().toString());
        frame.put("gatewayOffline", gatewayOffline.get());
        frame.put("bufferedCount", storeAndForwardQueue.size());
        frame.put("stations", stationSnapshots);

        try {
            wsHandler.broadcast(objectMapper.writeValueAsString(frame));
        } catch (Exception ignored) {
        }
    }

    public Map<String, Object> setGatewayOffline(boolean offline) {
        boolean prev = gatewayOffline.getAndSet(offline);
        long flushed = 0;
        if (prev && !offline && !storeAndForwardQueue.isEmpty()) {
            List<MesTelemetrySample> batch = new ArrayList<>();
            while (!storeAndForwardQueue.isEmpty()) {
                MesTelemetrySample s = storeAndForwardQueue.pollFirst();
                if (s != null) {
                    batch.add(s);
                }
            }
            sampleRepository.saveAll(batch);
            flushed = batch.size();
            lastFlushCount = flushed;
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("gatewayOffline", gatewayOffline.get());
        res.put("bufferedCount", storeAndForwardQueue.size());
        res.put("flushedCount", flushed);
        res.put("lastFlushCount", lastFlushCount);
        res.put("wsClients", wsHandler.getActiveClientCount());
        return res;
    }

    public Map<String, Object> getGatewayStatus() {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("gatewayOffline", gatewayOffline.get());
        res.put("bufferedCount", storeAndForwardQueue.size());
        res.put("lastFlushCount", lastFlushCount);
        res.put("wsClients", wsHandler.getActiveClientCount());
        return res;
    }

    /**
     * 生成高频传感器曲线（如 800 点 100Hz 振动/扭矩采样）并执行 Min-Max 特征保真压缩
     */
    public Map<String, Object> getWaveformComparison(String stationCode, int rawCount, int bucketCount) {
        int safeRaw = Math.max(100, Math.min(rawCount, 2000));
        int safeBuckets = Math.max(20, Math.min(bucketCount, safeRaw / 2));

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        List<Map<String, Object>> rawSeries = new ArrayList<>(safeRaw);
        double phase = rnd.nextDouble(0, Math.PI);

        for (int i = 0; i < safeRaw; i++) {
            double t = i * 10.0; // ms (100Hz)
            double signal = 2.2 + 0.85 * Math.sin(i * 0.08 + phase) + 0.32 * Math.cos(i * 0.37) + rnd.nextDouble(-0.18, 0.18);
            // 注入瞬态冲击尖峰，验证 Min-Max 压缩不会丢失异常峰值
            if (i == safeRaw / 3 || i == (safeRaw * 3) / 4) {
                signal += 1.95;
            }
            double rounded = Math.round(signal * 1000.0) / 1000.0;
            rawSeries.add(Map.of("t", t, "v", rounded));
        }

        // Min-Max 分桶压缩：每个桶保留最小值与最大值点，严格保真峰值与包络
        List<Map<String, Object>> compressed = new ArrayList<>();
        int numPairs = Math.max(10, safeBuckets / 2);
        double bucketSize = (double) safeRaw / numPairs;

        for (int b = 0; b < numPairs; b++) {
            int start = (int) Math.floor(b * bucketSize);
            int end = Math.min(safeRaw, (int) Math.floor((b + 1) * bucketSize));
            if (start >= end) continue;

            Map<String, Object> minPt = rawSeries.get(start);
            Map<String, Object> maxPt = rawSeries.get(start);
            for (int j = start; j < end; j++) {
                Map<String, Object> p = rawSeries.get(j);
                double val = ((Number) p.get("v")).doubleValue();
                if (val < ((Number) minPt.get("v")).doubleValue()) minPt = p;
                if (val > ((Number) maxPt.get("v")).doubleValue()) maxPt = p;
            }
            if (((Number) minPt.get("t")).doubleValue() <= ((Number) maxPt.get("t")).doubleValue()) {
                compressed.add(minPt);
                if (minPt != maxPt) compressed.add(maxPt);
            } else {
                compressed.add(maxPt);
                compressed.add(minPt);
            }
        }

        double ratio = Math.round((1.0 - (double) compressed.size() / safeRaw) * 1000.0) / 10.0;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("stationCode", stationCode);
        result.put("rawPoints", safeRaw);
        result.put("compressedPoints", compressed.size());
        result.put("compressionRatioPercent", ratio);
        result.put("rawSeries", rawSeries);
        result.put("compressedSeries", compressed);
        return result;
    }

    private double clamp(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }
}
