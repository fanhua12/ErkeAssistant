package com.erke.assistant.net;

import org.json.JSONObject;

public class ApiException extends Exception {

    private final String code;
    private final transient JSONObject payload;

    public ApiException(String code, String msg, JSONObject payload) {
        super("[" + code + "] " + msg);
        this.code = code;
        this.payload = payload;
    }

    public String getCode() {
        return code;
    }

    public JSONObject getPayload() {
        return payload;
    }

    public boolean isAuthExpired() {
        return "10005".equals(code) || "10004".equals(code) || "10007".equals(code);
    }
}
