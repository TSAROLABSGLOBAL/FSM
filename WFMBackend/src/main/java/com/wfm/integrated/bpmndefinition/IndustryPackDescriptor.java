package com.wfm.integrated.bpmndefinition;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Classpath industry solution pack descriptor (bpmn/packs/&lt;id&gt;/pack.json). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IndustryPackDescriptor(
        String id,
        String name,
        String description,
        String industry,
        String version,
        boolean available,
        List<Role> roles,
        List<PackProcess> processes) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Role(String id, String label) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PackProcess(
            @JsonProperty("process_key") String processKey,
            String name,
            String description,
            @JsonProperty("bpmn_resource") String bpmnResource,
            List<String> tags) {}
}
