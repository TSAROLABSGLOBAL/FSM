package com.wfm.integrated.bpmndefinition;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/**
 * Loads industry solution packs from classpath {@code bpmn/packs/<packId>/pack.json}.
 * Packs are product artefacts (Oracle-style solution packages), not per-tenant data.
 */
@Component
public class IndustryPackCatalog {

    private static final Logger log = LoggerFactory.getLogger(IndustryPackCatalog.class);
    private static final String PACK_GLOB = "classpath*:bpmn/packs/*/pack.json";

    private final ObjectMapper objectMapper;
    private final Map<String, IndustryPackDescriptor> packs = new ConcurrentHashMap<>();

    public IndustryPackCatalog(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        reload();
    }

    public void reload() {
        packs.clear();
        try {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources(PACK_GLOB);
            for (Resource resource : resources) {
                try (InputStream in = resource.getInputStream()) {
                    IndustryPackDescriptor pack =
                            objectMapper.readValue(in, IndustryPackDescriptor.class);
                    if (pack.id() == null || pack.id().isBlank()) {
                        log.warn("Skipping pack without id: {}", resource);
                        continue;
                    }
                    packs.put(pack.id(), pack);
                    log.info(
                            "Industry pack loaded id={} available={} processes={}",
                            pack.id(),
                            pack.available(),
                            pack.processes() != null ? pack.processes().size() : 0);
                } catch (IOException ex) {
                    log.warn("Failed to load industry pack {}: {}", resource, ex.getMessage());
                }
            }
        } catch (IOException ex) {
            log.warn("Industry pack catalogue scan failed: {}", ex.getMessage());
        }
    }

    public List<IndustryPackDescriptor> list() {
        return packs.values().stream()
                .sorted(Comparator.comparing(IndustryPackDescriptor::id))
                .toList();
    }

    public IndustryPackDescriptor require(String packId) {
        IndustryPackDescriptor pack = packs.get(packId);
        if (pack == null) {
            throw new ResourceNotFoundException("Industry pack not found: " + packId);
        }
        return pack;
    }

    public String readBpmnResource(String classpathPath) {
        if (classpathPath == null || classpathPath.isBlank()) {
            return null;
        }
        String path = classpathPath.startsWith("classpath:")
                ? classpathPath.substring("classpath:".length())
                : classpathPath;
        try {
            Resource resource =
                    new PathMatchingResourcePatternResolver().getResource("classpath:" + path);
            if (!resource.exists()) {
                return null;
            }
            try (InputStream in = resource.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException ex) {
            log.warn("Failed to read BPMN resource {}: {}", path, ex.getMessage());
            return null;
        }
    }

    /** Exposed for tests. */
    List<String> packIds() {
        return new ArrayList<>(packs.keySet());
    }
}
