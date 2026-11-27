package com.factory.mes.common;

public class MesBizException extends RuntimeException {
    private final String code;

    public MesBizException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
