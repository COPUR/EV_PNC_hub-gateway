package com.evpnc.hub.echx;

import com.evpnc.hub.core.Json;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;

/** OCPI 2.2.1 response envelope used by the e-clearing.net (ECHX) adapter. */
public record EchxResponse(int statusCode, String message, JsonNode data, Instant timestamp) {

    public static final int SUCCESS = 1000;
    public static final int INVALID_PARAMETERS = 2001;
    public static final int UNKNOWN_TOKEN = 2004;
    public static final int SERVER_ERROR = 3000;
    public static final int UNKNOWN_RECEIVER = 4001;
    public static final int FORWARDED_REQUEST_TIMEOUT = 4002;
    public static final int RECEIVER_NOT_CONNECTED = 4003;

    public String toJson() {
        ObjectNode out = Json.object();
        if (data != null) {
            out.set("data", data);
        }
        out.put("status_code", statusCode);
        if (message != null) {
            out.put("status_message", message);
        }
        out.put("timestamp", timestamp.toString());
        return out.toString();
    }

    public static EchxResponse parse(String text) {
        JsonNode root;
        try {
            root = Json.parse(text == null ? "" : text);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        JsonNode code = root.get("status_code");
        if (code == null || !code.isValueNode() || !code.canConvertToInt()) {
            return null;
        }
        return new EchxResponse(code.asInt(), Json.text(root, "status_message"), root.get("data"), Instant.EPOCH);
    }
}
