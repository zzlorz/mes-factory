package com.factory.mes.util;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 20/22 位工业追溯条码生成与解析工具：
 * [1位设计里程碑][1位工厂代码][4位规格号][2位项目参考号][6位生产日期yyMMdd][2位产线号][4位流水号] + 可选[2位段号]
 */
public final class BarcodeUtil {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyMMdd");

    private BarcodeUtil() {}

    public record BarcodeSegments(
            String designMilestone,
            String productionLocation,
            String specNo,
            String projectReference,
            String productionDate,
            LocalDate productionDateFormatted,
            String lineMachineNumber,
            String consecutiveNumber,
            String barcodeSleeve,
            String sleeveSegmentNumber
    ) {}

    public static String buildBarcode(
            String designMilestone,
            String productionLocation,
            String specNo,
            String projectReference,
            LocalDate prodDate,
            String lineNum,
            int seq
    ) {
        String m = padOrTrunc(designMilestone, 1, '1');
        String loc = padOrTrunc(productionLocation, 1, '3');
        String spec = padLeftZero(specNo, 4);
        String proj = padLeftZero(projectReference, 2);
        String date = prodDate.format(DATE_FMT);
        String line = padLeftZero(lineNum, 2);
        String seqStr = String.format("%04d", Math.max(1, seq % 10000));
        return m + loc + spec + proj + date + line + seqStr;
    }

    public static BarcodeSegments parse(String barcode) {
        if (barcode == null || barcode.length() < 20) {
            throw new IllegalArgumentException("条码长度不能小于20位，当前长度: " + (barcode == null ? 0 : barcode.length()));
        }
        String designMilestone = barcode.substring(0, 1);
        String productionLocation = barcode.substring(1, 2);
        String specNo = barcode.substring(2, 6);
        String projectReference = barcode.substring(6, 8);
        String prodDateStr = barcode.substring(8, 14);
        LocalDate parsedDate;
        try {
            parsedDate = LocalDate.parse(prodDateStr, DATE_FMT);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("条码生产日期格式非法(需yyMMdd): " + prodDateStr, e);
        }
        String lineNum = barcode.substring(14, 16);
        String seq = barcode.substring(16, 20);
        String base20 = barcode.substring(0, 20);
        String seg = barcode.length() >= 22 ? barcode.substring(20, 22) : null;
        return new BarcodeSegments(designMilestone, productionLocation, specNo, projectReference,
                prodDateStr, parsedDate, lineNum, seq, base20, seg);
    }

    public static String padLeftZero(String val, int len) {
        String digits = val == null ? "" : val.replaceAll("\\D", "");
        if (digits.length() > len) {
            return digits.substring(digits.length() - len);
        }
        return String.format("%" + len + "s", digits).replace(' ', '0');
    }

    private static String padOrTrunc(String val, int len, char fallback) {
        if (val == null || val.isBlank()) {
            return String.valueOf(fallback).repeat(len);
        }
        String clean = val.trim();
        return clean.length() >= len ? clean.substring(0, len) : clean + String.valueOf(fallback).repeat(len - clean.length());
    }
}
