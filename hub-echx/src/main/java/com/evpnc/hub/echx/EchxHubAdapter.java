package com.evpnc.hub.echx;

import com.evpnc.hub.core.AuthChannel;
import com.evpnc.hub.core.AuthorizeDecision;
import com.evpnc.hub.core.AuthorizeRequest;
import com.evpnc.hub.core.AuthorizationPolicy;
import com.evpnc.hub.core.CdrSink;
import com.evpnc.hub.core.DecisionOutcome;
import com.evpnc.hub.core.DecisionReason;
import com.evpnc.hub.core.FailureClass;
import com.evpnc.hub.core.HttpRequestSpec;
import com.evpnc.hub.core.HttpResponseSpec;
import com.evpnc.hub.core.Hub;
import com.evpnc.hub.core.HubAdapter;
import com.evpnc.hub.core.HubCapability;
import com.evpnc.hub.core.HubCdr;
import com.evpnc.hub.core.HubException;
import com.evpnc.hub.core.HubTransport;
import com.evpnc.hub.core.Json;
import com.evpnc.hub.core.PricedBy;
import com.evpnc.hub.core.RemoteRejection;
import com.evpnc.hub.core.RemoteResult;
import com.evpnc.hub.core.RemoteSessionPort;
import com.evpnc.hub.core.RemoteStart;
import com.evpnc.hub.core.RemoteStop;
import com.evpnc.hub.core.TokenRef;
import com.evpnc.hub.core.TokenType;
import com.evpnc.hub.core.TransportTimeout;
import com.evpnc.hub.core.ocpi221.ConversionTable;
import com.evpnc.hub.core.ocpi221.Ocpi221Compat;
import com.evpnc.hub.core.ocpi221.Ocpi221Config;
import com.evpnc.hub.core.ocpi221.OcpiHeaders;
import com.evpnc.hub.core.ocpi221.OcpiObject;
import com.evpnc.hub.core.profile.ProfileDocument;
import com.evpnc.hub.core.profile.Profiles;
import com.evpnc.hub.core.resilience.CdrIntake;
import com.evpnc.hub.core.resilience.GuardedDecision;
import com.evpnc.hub.core.resilience.GuardedPolicy;
import com.evpnc.hub.core.resilience.IdempotencyStore;
import com.evpnc.hub.core.resilience.InMemoryIdempotencyStore;
import com.evpnc.hub.core.resilience.TimeBudget;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * e-clearing.net (ECHX) Phase-5 OCPI 2.2.1 eMSP hub adapter (ADR-0004, ADR-0018).
 *
 * <p>Reuses {@link Ocpi221Compat} for canonical OCPI 2.3.0 <-> 2.2.1 conversion and applies ECHX overlay rules from
 * {@code e-clearing-echx-ocpi-2.2.1.profile.yaml}, including placeholder {@code "-"} normalization on inbound
 * locations.
 */
public final class EchxHubAdapter implements HubAdapter, RemoteSessionPort {
    public static final String CONVERSION_TABLE = "ocpi-2.3.0-to-2.2.1.conversion.yaml";

    private final EchxConfig config;
    private final EchxProfile echxProfile;
    private final Ocpi221Compat compat;
    private final CdrIntake cdrIntake;
    private final GuardedPolicy policy;
    private final HubTransport transport;
    private final Clock clock;

    public EchxHubAdapter(
            EchxConfig config,
            AuthorizationPolicy policy,
            CdrSink cdrSink,
            HubTransport transport,
            Clock clock) {
        this(config, policy, cdrSink, transport, clock, new InMemoryIdempotencyStore(), EchxProfile.load());
    }

    public EchxHubAdapter(
            EchxConfig config,
            AuthorizationPolicy policy,
            CdrSink cdrSink,
            HubTransport transport,
            Clock clock,
            IdempotencyStore idempotency,
            EchxProfile echxProfile) {
        this.config = Objects.requireNonNull(config, "config");
        this.echxProfile = Objects.requireNonNull(echxProfile, "echxProfile");
        this.compat = new Ocpi221Compat(
                Hub.E_CLEARING,
                new Ocpi221Config(config.hubParty().countryCode(), config.hubParty().partyId()));
        ConversionTable.from(Profiles.fromClasspath(CONVERSION_TABLE)).verifyCovered(Ocpi221Compat.COVERAGE.keySet());
        this.cdrIntake = new CdrIntake(Objects.requireNonNull(cdrSink, "cdrSink"), Objects.requireNonNull(idempotency, "idempotency"));
        this.policy = new GuardedPolicy(Objects.requireNonNull(policy, "policy"));
        this.transport = Objects.requireNonNull(transport, "transport");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Hub hub() {
        return Hub.E_CLEARING;
    }

    @Override
    public Set<HubCapability> capabilities() {
        return Set.of(
                HubCapability.ONLINE_AUTHORIZE,
                HubCapability.REMOTE_START,
                HubCapability.REMOTE_STOP,
                HubCapability.CDR_RECEIVE);
    }

    @Override
    public ProfileDocument profile() {
        return echxProfile.document();
    }

    public EchxProfile echxProfile() {
        return echxProfile;
    }

    public Ocpi221Compat compat() {
        return compat;
    }

    /** ECHX locations may carry {@code "-"} in mandatory string fields; treat that placeholder as absent. */
    public String normalizePlaceholder(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() || echxProfile.missingFieldPlaceholder().equals(trimmed) ? null : trimmed;
    }

    public EchxResponse authorize(String tokenUid, String type, String body) {
        Instant now = clock.instant();
        if (tokenUid == null || tokenUid.isBlank()) {
            return new EchxResponse(EchxResponse.INVALID_PARAMETERS, "token_uid is required", null, now);
        }
        ObjectNode locationReferences = parseLocationReferences(body);
        String evseId = null;
        if (locationReferences != null && locationReferences.get("evse_uids") != null
                && locationReferences.get("evse_uids").isArray()
                && !locationReferences.get("evse_uids").isEmpty()) {
            evseId = normalizePlaceholder(Json.scalar(locationReferences.get("evse_uids").get(0)));
        }
        String locationId = locationReferences == null ? null
                : normalizePlaceholder(Json.text(locationReferences, "location_id"));

        TokenRef token = toCanonicalToken(tokenUid, type);
        if (token == null) {
            return new EchxResponse(EchxResponse.UNKNOWN_TOKEN, "Unknown Token", null, now);
        }

        AuthorizeRequest request = new AuthorizeRequest(
                Hub.E_CLEARING,
                "echx-" + now.toEpochMilli() + "-" + token.uid(),
                AuthChannel.TOKEN_AUTHORIZE,
                token,
                now,
                evseId,
                locationId,
                null,
                null);

        GuardedDecision guarded = policy.decide(request, TimeBudget.starting(clock, config.authorizeBudget()));
        if (!(guarded instanceof GuardedDecision.Decided decided)) {
            return new EchxResponse(EchxResponse.SERVER_ERROR, "authorization unavailable", null, now);
        }
        if (decided.decision() instanceof AuthorizeDecision.Allowed allowed) {
            return new EchxResponse(
                    EchxResponse.SUCCESS,
                    "Success",
                    authorizationInfo("ALLOWED", token, locationReferences, allowed.authorizationReference(), now),
                    now);
        }
        AuthorizeDecision.Denied denied = (AuthorizeDecision.Denied) decided.decision();
        if (denied.reasons().contains(DecisionReason.TOKEN_UNKNOWN)) {
            return new EchxResponse(EchxResponse.UNKNOWN_TOKEN, "Unknown Token", null, now);
        }
        return new EchxResponse(
                EchxResponse.SUCCESS,
                "Success",
                authorizationInfo(allowedType(denied.outcome()), token, null, null, now),
                now);
    }

    public EchxResponse receiveCdr(String body) {
        Instant now = clock.instant();
        ObjectNode cdr;
        try {
            JsonNode parsed = Json.parse(body == null ? "" : body);
            if (!(parsed instanceof ObjectNode object)) {
                return new EchxResponse(EchxResponse.INVALID_PARAMETERS, "body is not a CDR", null, now);
            }
            cdr = object;
        } catch (IllegalArgumentException e) {
            return new EchxResponse(EchxResponse.INVALID_PARAMETERS, "body is not a CDR", null, now);
        }
        String id = normalizePlaceholder(Json.text(cdr, "id"));
        if (id == null) {
            return new EchxResponse(EchxResponse.INVALID_PARAMETERS, "id missing", null, now);
        }
        ObjectNode canonical = compat.inbound(OcpiObject.CDR, cdr).json();
        cdrIntake.receive(toHubCdr(canonical, id));
        return new EchxResponse(EchxResponse.SUCCESS, "Success", null, now);
    }

    @Override
    public RemoteResult start(RemoteStart command) {
        compat.checkCommand("START_SESSION");
        if (command.locationId() == null || command.locationId().isBlank()) {
            throw new HubException(
                    Hub.E_CLEARING, FailureClass.NON_RETRYABLE, "LOCATION_REQUIRED",
                    "START_SESSION needs the CPO's location_id");
        }
        ObjectNode wire = Json.object();
        wire.put("response_url", config.callbackBase() + "/START_SESSION/" + command.requestId());
        wire.set("token", canonicalTokenJson(command.token(), clock.instant().toString()));
        wire.put("location_id", command.locationId());
        wire.put("evse_uid", command.evseId());
        if (command.connectorId() != null) {
            wire.put("connector_id", command.connectorId());
        }
        wire.put("authorization_reference", command.requestId());
        return sendCommand("START_SESSION", command.requestId(), compat.outbound(OcpiObject.START_SESSION, wire));
    }

    @Override
    public RemoteResult stop(RemoteStop command) {
        compat.checkCommand("STOP_SESSION");
        ObjectNode body = Json.object();
        body.put("response_url", config.callbackBase() + "/STOP_SESSION/" + command.hubSessionId());
        body.put("session_id", command.hubSessionId());
        return sendCommand("STOP_SESSION", command.hubSessionId(), body);
    }

    private RemoteResult sendCommand(String type, String requestId, ObjectNode body) {
        HttpRequestSpec request = new HttpRequestSpec(
                "POST",
                config.commandsPath() + "/" + type,
                OcpiHeaders.request("commands", config.ourParty(), config.hubParty(),
                        config.tokenForHub().reveal(), requestId, requestId),
                body.toString());
        HttpResponseSpec response;
        try {
            response = transport.send(request);
        } catch (TransportTimeout e) {
            return new RemoteResult.UnknownState("no answer from ECHX: " + e.getMessage());
        }
        if (response.status() == 429 || response.status() >= 500) {
            throw new HubException(Hub.E_CLEARING, FailureClass.RETRYABLE, Integer.toString(response.status()),
                    "ECHX asked us to wait or failed");
        }
        if (response.status() < 200 || response.status() > 299) {
            throw new HubException(Hub.E_CLEARING, FailureClass.NON_RETRYABLE, Integer.toString(response.status()),
                    "ECHX refused the command");
        }
        EchxResponse envelope = EchxResponse.parse(response.body());
        if (envelope == null) {
            throw new HubException(Hub.E_CLEARING, FailureClass.NON_RETRYABLE, null, "answer is not an OCPI response");
        }
        int code = envelope.statusCode();
        if (code == EchxResponse.SUCCESS) {
            JsonNode data = envelope.data();
            String result = data != null && data.isObject() ? Json.text(data, "result") : null;
            if ("ACCEPTED".equals(result)) {
                return new RemoteResult.Accepted(null);
            }
            if ("REJECTED".equals(result) || "NOT_SUPPORTED".equals(result) || "UNKNOWN_SESSION".equals(result)) {
                return new RemoteResult.Rejected(result, RemoteRejection.OTHER);
            }
            throw new HubException(Hub.E_CLEARING, FailureClass.NON_RETRYABLE, null,
                    "unknown command result '" + result + "'");
        }
        if (code == EchxResponse.UNKNOWN_RECEIVER) {
            return new RemoteResult.Rejected("4001", RemoteRejection.PARTNER_UNKNOWN, envelope.message());
        }
        if (code == EchxResponse.RECEIVER_NOT_CONNECTED) {
            return new RemoteResult.Rejected("4003", RemoteRejection.PARTNER_UNREACHABLE, envelope.message());
        }
        if (code == EchxResponse.FORWARDED_REQUEST_TIMEOUT) {
            return new RemoteResult.UnknownState("ECHX timed out forwarding the command (4002)");
        }
        if (code >= 3000 && code <= 3999) {
            throw new HubException(Hub.E_CLEARING, FailureClass.RETRYABLE, Integer.toString(code), "ECHX server error");
        }
        throw new HubException(Hub.E_CLEARING, FailureClass.NON_RETRYABLE, Integer.toString(code),
                envelope.message() != null ? envelope.message() : "client error");
    }

    private ObjectNode authorizationInfo(
            String allowed, TokenRef token, ObjectNode location, String reference, Instant now) {
        ObjectNode out = Json.object();
        out.put("allowed", allowed);
        out.set("token", compat.outbound(OcpiObject.TOKEN, canonicalTokenJson(token, now.toString())));
        if ("ALLOWED".equals(allowed) && location != null) {
            out.set("location", location);
        }
        if (reference != null) {
            out.put("authorization_reference", reference.substring(0, Math.min(reference.length(), 36)));
        }
        return out;
    }

    private ObjectNode canonicalTokenJson(TokenRef token, String lastUpdated) {
        ObjectNode out = Json.object();
        out.put("country_code", config.ourParty().countryCode());
        out.put("party_id", config.ourParty().partyId());
        out.put("uid", token.uid());
        out.put("type", token.type().name());
        out.put("contract_id", token.contractId() != null ? token.contractId() : token.uid());
        out.put("issuer", config.issuer());
        out.put("valid", true);
        out.put("whitelist", "NEVER");
        out.put("last_updated", lastUpdated);
        return out;
    }

    private TokenRef toCanonicalToken(String uid, String type) {
        String trimmed = uid.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String wireType = (type == null ? "RFID" : type).toUpperCase(Locale.ROOT);
        ObjectNode wire = Json.object();
        wire.put("uid", trimmed);
        wire.put("type", wireType);
        ObjectNode converted = compat.inbound(OcpiObject.TOKEN, wire).json();
        TokenType canonicalType;
        try {
            canonicalType = TokenType.valueOf(converted.get("type").asText());
        } catch (IllegalArgumentException e) {
            return null;
        }
        return new TokenRef(trimmed, canonicalType, Json.text(converted, "contract_id"));
    }

    private HubCdr toHubCdr(ObjectNode cdr, String id) {
        JsonNode location = cdr.get("cdr_location");
        JsonNode token = cdr.get("cdr_token");
        String sessionId = normalizePlaceholder(Json.text(cdr, "session_id"));
        if (sessionId == null) {
            sessionId = "cdr:" + Json.text(cdr, "country_code") + "-" + Json.text(cdr, "party_id") + "-" + id;
        }
        String evseId = null;
        if (location != null && location.isObject()) {
            evseId = normalizePlaceholder(Json.text(location, "evse_id"));
            if (evseId == null) {
                evseId = normalizePlaceholder(Json.text(location, "evse_uid"));
            }
        }
        TokenRef tokenRef = null;
        if (token != null && token.isObject() && Json.text(token, "uid") != null) {
            TokenType type;
            try {
                type = TokenType.valueOf(token.get("type").asText());
            } catch (IllegalArgumentException | NullPointerException e) {
                type = TokenType.OTHER;
            }
            tokenRef = new TokenRef(Json.text(token, "uid"), type, Json.text(token, "contract_id"));
        }
        PricedBy pricedBy = cdr.has("total_cost") ? PricedBy.CPO : PricedBy.NOBODY;
        return new HubCdr(
                Hub.E_CLEARING,
                sessionId,
                evseId,
                tokenRef,
                instant(Json.text(cdr, "start_date_time")),
                instant(Json.text(cdr, "end_date_time")),
                doubleOrNull(cdr.get("total_energy")),
                pricedBy)
                .withOcpi(cdr);
    }

    private static ObjectNode parseLocationReferences(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            JsonNode parsed = Json.parse(body);
            return parsed instanceof ObjectNode obj ? obj : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String allowedType(DecisionOutcome outcome) {
        return switch (outcome) {
            case ALLOWED -> "ALLOWED";
            case BLOCKED -> "BLOCKED";
            case NO_CREDIT -> "NO_CREDIT";
            case NOT_ALLOWED -> "NOT_ALLOWED";
        };
    }

    private static Double doubleOrNull(JsonNode node) {
        String text = Json.scalar(node);
        if (text == null) {
            return null;
        }
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Instant instant(String text) {
        if (text == null) {
            return null;
        }
        try {
            return Instant.parse(text.endsWith("Z") ? text : text + "Z");
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
