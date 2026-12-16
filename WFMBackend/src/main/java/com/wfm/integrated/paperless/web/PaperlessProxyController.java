package com.wfm.integrated.paperless.web;

import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.paperless.config.PaperlessProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Proxies Paperless-ngx REST API (parity with WFMApp /api/paperless/rest/*).
 * Configure {@code wfm.paperless.base-url} (e.g. http://localhost:8020).
 */
@RestController
@RequestMapping("/api/paperless/rest")
public class PaperlessProxyController {

    private final RestClient restClient;
    private final PaperlessProperties properties;

    public PaperlessProxyController(PaperlessProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        String base = properties.baseUrl() != null ? properties.baseUrl() : "";
        this.restClient = builder.baseUrl(base.replaceAll("/$", "")).build();
    }

    @RequestMapping("/**")
    public ResponseEntity<byte[]> proxy(
            HttpServletRequest request, @RequestBody(required = false) byte[] body) throws IOException {
        if (properties.baseUrl() == null || properties.baseUrl().isBlank()) {
            throw new DownstreamServiceException(
                    "Paperless is not configured (set wfm.paperless.base-url)", 502);
        }

        String path =
                (String)
                        request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE);
        String relative = path != null ? path.replaceFirst("^/api/paperless/rest/?", "") : "";
        if (!relative.isEmpty() && !relative.endsWith("/") && !relative.contains(".")) {
            relative = relative + "/";
        }
        String query = request.getQueryString();
        String target = "/" + relative + (query != null ? "?" + query : "");

        boolean upload =
                HttpMethod.POST.matches(request.getMethod())
                        && (relative.contains("post_document") || isMultipart(request));
        int timeoutSec =
                upload ? properties.uploadTimeoutSeconds() : properties.requestTimeoutSeconds();

        RestClient.RequestBodySpec spec =
                restClient
                        .method(HttpMethod.valueOf(request.getMethod()))
                        .uri(URI.create(target))
                        .headers(h -> copyHeaders(request, h));

        RestClient.ResponseSpec responseSpec;
        if (allowsBody(request.getMethod()) && body != null && body.length > 0) {
            responseSpec = spec.body(body).retrieve();
        } else {
            responseSpec = spec.retrieve();
        }

        try {
            return responseSpec.toEntity(byte[].class);
        } catch (RestClientException ex) {
            throw new DownstreamServiceException("Paperless proxy failed: " + ex.getMessage(), 502);
        }
    }

    private static boolean allowsBody(String method) {
        return HttpMethod.POST.matches(method)
                || HttpMethod.PUT.matches(method)
                || HttpMethod.PATCH.matches(method);
    }

    private static boolean isMultipart(HttpServletRequest request) {
        String ct = request.getContentType();
        return ct != null && ct.toLowerCase().contains("multipart");
    }

    private static void copyHeaders(HttpServletRequest request, HttpHeaders headers) {
        String auth = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (auth != null) {
            headers.set(HttpHeaders.AUTHORIZATION, auth);
        }
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        headers.set(HttpHeaders.ACCEPT, accept != null ? accept : MediaType.APPLICATION_JSON_VALUE);
        String contentType = request.getContentType();
        if (contentType != null) {
            headers.set(HttpHeaders.CONTENT_TYPE, contentType);
        }
        if (allowsBody(request.getMethod())) {
            headers.set(HttpHeaders.ORIGIN, propertiesOrigin(request));
            headers.set(HttpHeaders.REFERER, propertiesOrigin(request) + "/");
        }
    }

    private static String propertiesOrigin(HttpServletRequest request) {
        String configured = System.getenv("PAPERLESS_PUBLIC_ORIGIN");
        if (configured != null && !configured.isBlank()) {
            return configured.replaceAll("/$", "");
        }
        return request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort();
    }
}
