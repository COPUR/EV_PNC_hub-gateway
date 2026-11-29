package com.evpnc.hub.echx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.evpnc.hub.core.AuthorizeDecision;
import com.evpnc.hub.core.DecisionOutcome;
import com.evpnc.hub.core.DecisionReason;
import com.evpnc.hub.core.FakeTransport;
import com.evpnc.hub.core.Hub;
import com.evpnc.hub.core.HubAdapter;
import com.evpnc.hub.core.HubAdapterContract;
import com.evpnc.hub.core.HubCapability;
import com.evpnc.hub.core.Json;
import com.evpnc.hub.core.MutableClock;
import com.evpnc.hub.core.RecordingSink;
import com.evpnc.hub.core.RemoteResult;
import com.evpnc.hub.core.RemoteStart;
import com.evpnc.hub.core.RemoteStop;
import com.evpnc.hub.core.Secret;
import com.evpnc.hub.core.TokenRef;
import com.evpnc.hub.core.TokenType;
import com.evpnc.hub.core.ocpi221.OcpiParty;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EchxHubAdapterTest extends HubAdapterContract {
    private static final EchxConfig CONFIG = new EchxConfig(
            new OcpiParty("TR", "EVP"),
            new OcpiParty("DE", "ECH"),
            new Secret("hub-secret"),
            "https://emsp.example/ocpi/2.2.1/commands");

    private final FakeTransport transport = new FakeTransport();
    private final RecordingSink sink = new RecordingSink();
    private final MutableClock clock = new MutableClock();
    private final EchxHubAdapter adapter = new EchxHubAdapter(
            CONFIG,
            request -> new AuthorizeDecision.Allowed(List.of(), "DIRECT-123"),
            sink,
            transport,
            clock);

    @Override
    protected HubAdapter adapter() {
        return adapter;
    }

    @Test
    void profileLoadsFromVendoredYamlAndExposesEchxRules() {
        EchxProfile profile = adapter.echxProfile();
        assertEquals(Hub.E_CLEARING, adapter.hub());
        assertEquals(List.of("2.1.1", "2.2.1"), profile.offeredVersions());
        assertEquals("echs-q.e-clearing.net", profile.qaHost());
        assertTrue(profile.followLinkHeader());
        assertFalse(profile.xTotalCountReliable());
        assertEquals(50_000, profile.maxLimit("locations"));
        assertEquals(1_000_000, profile.maxLimit("tokens"));
        assertEquals("-", profile.missingFieldPlaceholder());
        assertEquals(35, profile.cdrRetentionDays());
        assertFalse(profile.supportedModules().contains("chargingprofiles"));
    }

    @Test
    void claimsOnlyImplementedCapabilities() {
        assertEquals(
                Set.of(
                        HubCapability.ONLINE_AUTHORIZE,
                        HubCapability.REMOTE_START,
                        HubCapability.REMOTE_STOP,
                        HubCapability.CDR_RECEIVE),
                adapter.capabilities());
        assertFalse(adapter.capabilities().contains(HubCapability.PLUG_AND_CHARGE_CONTRACTS));
    }

    @Test
    void normalizesDashPlaceholderPerEchxDataQualityRule() {
        assertNull(adapter.normalizePlaceholder("-"));
        assertNull(adapter.normalizePlaceholder("  - "));
        assertNull(adapter.normalizePlaceholder(""));
        assertEquals("Test St. 1", adapter.normalizePlaceholder("Test St. 1"));
    }

    @Test
    void authorizeHandlesAllowedAndUnknownToken() {
        EchxResponse ok = adapter.authorize("04A2B3C4D5E6F7", "RFID", "{\"location_id\":\"LOC1\"}");
        assertEquals(EchxResponse.SUCCESS, ok.statusCode());
        assertEquals("ALLOWED", ok.data().get("allowed").asText());
        assertEquals("DIRECT-123", ok.data().get("authorization_reference").asText());

        EchxHubAdapter denying = new EchxHubAdapter(
                CONFIG,
                request -> new AuthorizeDecision.Denied(DecisionOutcome.BLOCKED, List.of(DecisionReason.TOKEN_UNKNOWN)),
                sink,
                transport,
                clock);
        EchxResponse denied = denying.authorize("04A2B3C4D5E6F7", "RFID", "{}");
        assertEquals(EchxResponse.UNKNOWN_TOKEN, denied.statusCode());
    }

    @Test
    void receiveCdrConvertsOcpi221ToCanonicalAndDeduplicates() {
        String cdrBody = """
                {
                  "country_code": "DE",
                  "party_id": "CPO",
                  "id": "CDR-ECHX-1",
                  "session_id": "SES-ECHX-1",
                  "start_date_time": "2026-11-02T09:15:00Z",
                  "end_date_time": "2026-11-02T09:45:00Z",
                  "cdr_token": {"uid": "TR-EVP-C00000001-1", "type": "OTHER"},
                  "cdr_location": {"evse_id": "DE*CPO*E1*1"},
                  "total_energy": 18.5,
                  "total_cost": {"excl_vat": 100.0, "incl_vat": 119.0}
                }
                """;
        EchxResponse first = adapter.receiveCdr(cdrBody);
        EchxResponse duplicate = adapter.receiveCdr(cdrBody);
        assertEquals(EchxResponse.SUCCESS, first.statusCode());
        assertEquals(EchxResponse.SUCCESS, duplicate.statusCode());
        assertEquals(1, sink.received.size());
        assertEquals(Hub.E_CLEARING, sink.received.get(0).hub());
        assertEquals(TokenType.EMAID, sink.received.get(0).token().type());
        assertEquals(100.0, sink.received.get(0).ocpi().get("total_cost").get("before_taxes").asDouble());
    }

    @Test
    void remoteStartAndStopPreserveAuthorizationReferenceAndRouteToTransport() {
        transport.answers(200, "{\"status_code\":1000,\"data\":{\"result\":\"ACCEPTED\",\"timeout\":60}}");
        RemoteResult startResult = adapter.start(new RemoteStart(
                Hub.E_CLEARING,
                "DIRECT-123",
                new TokenRef("TR-EVP-C00000001-1", TokenType.EMAID, "TR-EVP-C00000001-1"),
                "DE*CPO*E1*1",
                "LOC-1",
                "1"));
        assertInstanceOf(RemoteResult.Accepted.class, startResult);
        JsonNode sentStart = Json.parse(transport.sent.get(0).body());
        assertEquals("DIRECT-123", sentStart.get("authorization_reference").asText());
        assertEquals("OTHER", sentStart.get("token").get("type").asText());

        transport.answers(200, "{\"status_code\":1000,\"data\":{\"result\":\"ACCEPTED\",\"timeout\":60}}");
        RemoteResult stopResult = adapter.stop(new RemoteStop(Hub.E_CLEARING, "SES-ECHX-1", "DE*CPO*E1*1"));
        assertInstanceOf(RemoteResult.Accepted.class, stopResult);
        assertTrue(transport.sent.get(1).path().endsWith("/STOP_SESSION"));
    }
}
