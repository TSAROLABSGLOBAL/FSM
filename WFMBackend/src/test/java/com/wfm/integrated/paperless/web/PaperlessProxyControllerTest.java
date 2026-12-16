package com.wfm.integrated.paperless.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.paperless.config.PaperlessProperties;
import java.io.IOException;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.HandlerMapping;

class PaperlessProxyControllerTest {

    private MockWebServer server;
    private PaperlessProxyController controller;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        PaperlessProperties props =
                new PaperlessProperties(server.url("/").toString().replaceAll("/$", ""), 5, 10);
        controller = new PaperlessProxyController(props, RestClient.builder());
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Test
    void proxy_getForwardsToUpstream() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(200).setBody("{\"count\":1}"));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/paperless/rest/documents/");
        request.setAttribute(
                HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, "/api/paperless/rest/documents/");

        ResponseEntity<byte[]> response = controller.proxy(request, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new String(response.getBody())).contains("count");

        RecordedRequest recorded = server.takeRequest();
        assertThat(recorded.getPath()).startsWith("/documents/");
    }

    @Test
    void proxy_missingBaseUrl_throws502() {
        PaperlessProxyController unconfigured =
                new PaperlessProxyController(new PaperlessProperties("", 5, 10), RestClient.builder());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/paperless/rest/documents/");
        request.setAttribute(
                HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, "/api/paperless/rest/documents/");

        assertThatThrownBy(() -> unconfigured.proxy(request, null))
                .isInstanceOf(DownstreamServiceException.class);
    }

    @Test
    void proxy_postWithBody_forwardsBody() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(201).setBody("{\"id\":1}"));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/paperless/rest/documents/post_document/");
        request.setAttribute(
                HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE,
                "/api/paperless/rest/documents/post_document/");
        request.setContentType("application/json");
        byte[] body = "{\"title\":\"test\"}".getBytes();

        ResponseEntity<byte[]> response = controller.proxy(request, body);

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        RecordedRequest recorded = server.takeRequest();
        assertThat(recorded.getMethod()).isEqualTo("POST");
    }
}
