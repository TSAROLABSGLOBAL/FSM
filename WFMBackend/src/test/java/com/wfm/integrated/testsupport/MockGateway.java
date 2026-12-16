package com.wfm.integrated.testsupport;

import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.nio.file.Path;

/**
 * Single WireMock gateway that stubs all external HTTP calls (BPMN, Paperless, Expo, UIM, OSM).
 *
 * <p>Stubs are loaded from {@code mocks/} at the repo root — pure JSON, no Java changes needed
 * when adding a new integration. Point any external URL at {@link #baseUrl()} in tests.
 *
 * <p>Usage:
 * <pre>{@code
 *   @RegisterExtension
 *   static final WireMockExtension WM = MockGateway.extension();
 *
 *   @DynamicPropertySource
 *   static void props(DynamicPropertyRegistry r) {
 *       r.add("wfm.integration.bpmn.base-url", WM::baseUrl);
 *       r.add("PAPERLESS_SERVICE_URL", WM::baseUrl);
 *       r.add("EXPO_PUSH_URL", () -> WM.baseUrl() + "/--/api/v2/push/send");
 *   }
 * }</pre>
 */
public final class MockGateway {

    private MockGateway() {}

    public static WireMockExtension extension() {
        return WireMockExtension.newInstance()
                .options(WireMockConfiguration.wireMockConfig()
                        .dynamicPort()
                        .usingFilesUnderDirectory(mocksDir()))
                .build();
    }

    /** Absolute path to {@code mocks/} at repo root, injected by Gradle via {@code mocks.dir}. */
    static String mocksDir() {
        String prop = System.getProperty("mocks.dir");
        if (prop != null && !prop.isBlank()) {
            return prop;
        }
        // Fallback when running directly from an IDE: walk up from working dir
        return Path.of(System.getProperty("user.dir")).resolve("../mocks").normalize().toString();
    }
}
