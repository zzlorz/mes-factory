package com.factory.mes.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class JwtUtil {
    private static final Base64.Encoder B64_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_DEC = Base64.getUrlDecoder();

    private final ObjectMapper objectMapper;
    private final byte[] secretBytes;
    private final long ttlSeconds;

    public JwtUtil(
            ObjectMapper objectMapper,
            @Value("${mes.auth.jwt-secret:SmartFactory-MES-L1-L3-JwtSecretKey-2026-ChangeInProd}") String secret,
            @Value("${mes.auth.jwt-ttl-seconds:43200}") long ttlSeconds) {
        this.objectMapper = objectMapper;
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
    }

    public String createToken(String empNo, String authChannel) {
        try {
            long now = Instant.now().getEpochSecond();
            Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sub", empNo);
            payload.put("ch", authChannel);
            payload.put("iat", now);
            payload.put("exp", now + ttlSeconds);

            String hPart = B64_ENC.encodeToString(objectMapper.writeValueAsBytes(header));
            String pPart = B64_ENC.encodeToString(objectMapper.writeValueAsBytes(payload));
            String unsigned = hPart + "." + pPart;
            String sig = sign(unsigned);
            return unsigned + "." + sig;
        } catch (Exception ex) {
            throw new IllegalStateException("JWT 生成失败", ex);
        }
    }

    public Map<String, Object> parseAndValidate(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return null;
        }
        try {
            String unsigned = parts[0] + "." + parts[1];
            String expectedSig = sign(unsigned);
            if (!MessageDigest.isEqual(
                    expectedSig.getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8))) {
                return null;
            }
            byte[] payloadBytes = B64_DEC.decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(payloadBytes, new TypeReference<>() {});
            Object expObj = claims.get("exp");
            long exp = expObj instanceof Number ? ((Number) expObj).longValue() : 0L;
            if (Instant.now().getEpochSecond() > exp) {
                return null;
            }
            return claims;
        } catch (Exception ex) {
            return null;
        }
    }

    private String sign(String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
        byte[] sig = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        return B64_ENC.encodeToString(sig);
    }
}
