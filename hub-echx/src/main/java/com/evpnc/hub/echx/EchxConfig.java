package com.evpnc.hub.echx;

import com.evpnc.hub.core.Secret;
import com.evpnc.hub.core.ocpi221.OcpiParty;
import java.time.Duration;
import java.util.Objects;

/** Configuration for the e-clearing.net (ECHX) Phase-5 OCPI 2.2.1 adapter. */
public record EchxConfig(
        OcpiParty ourParty,
        OcpiParty hubParty,
        Secret tokenForHub,
        String callbackBase,
        String commandsPath,
        Duration authorizeBudget,
        String issuer) {

    public EchxConfig {
        Objects.requireNonNull(ourParty, "ourParty");
        Objects.requireNonNull(hubParty, "hubParty");
        Objects.requireNonNull(tokenForHub, "tokenForHub");
        Objects.requireNonNull(callbackBase, "callbackBase");
        Objects.requireNonNull(commandsPath, "commandsPath");
        Objects.requireNonNull(authorizeBudget, "authorizeBudget");
        Objects.requireNonNull(issuer, "issuer");
    }

    public EchxConfig(OcpiParty ourParty, OcpiParty hubParty, Secret tokenForHub, String callbackBase) {
        this(ourParty, hubParty, tokenForHub, callbackBase, "/ocpi/2.2.1/commands", Duration.ofSeconds(8), "EV_PNC");
    }
}
