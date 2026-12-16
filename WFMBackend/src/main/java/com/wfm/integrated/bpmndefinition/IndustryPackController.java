package com.wfm.integrated.bpmndefinition;

import com.wfm.integrated.bpmndefinition.IndustryPackDtos.InstallRequest;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.InstallResponse;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.PackDetail;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.PackSummary;
import com.wfm.integrated.security.TokenPrincipal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Industry solution packs — browse prepackaged vertical workflows and clone into the tenant.
 */
@RestController
@RequestMapping("/bpmn/industry-packs")
public class IndustryPackController {

    private static final String DEFAULT_TENANT = "default";

    private final IndustryPackService service;

    public IndustryPackController(IndustryPackService service) {
        this.service = service;
    }

    @GetMapping
    public List<PackSummary> list(@AuthenticationPrincipal TokenPrincipal principal) {
        return service.listPacks();
    }

    @GetMapping("/{packId}")
    public PackDetail get(
            @PathVariable String packId, @AuthenticationPrincipal TokenPrincipal principal) {
        return service.getPack(packId);
    }

    @PostMapping("/{packId}/install")
    @ResponseStatus(HttpStatus.CREATED)
    public InstallResponse install(
            @PathVariable String packId,
            @RequestBody(required = false) InstallRequest request,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return service.install(packId, tenant(principal), request != null ? request : new InstallRequest(null, null, null));
    }

    private static String tenant(TokenPrincipal principal) {
        return principal != null && principal.tenantId() != null ? principal.tenantId() : DEFAULT_TENANT;
    }
}
