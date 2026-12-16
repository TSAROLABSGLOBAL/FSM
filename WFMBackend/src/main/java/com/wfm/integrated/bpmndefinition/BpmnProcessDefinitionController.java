package com.wfm.integrated.bpmndefinition;

import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.CreateRequest;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.DefinitionResponse;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.DeployResponse;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.UpdateRequest;
import com.wfm.integrated.security.TokenPrincipal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bpmn/process-definitions")
public class BpmnProcessDefinitionController {

    private static final String DEFAULT_TENANT = "default";

    private final BpmnProcessDefinitionService service;

    public BpmnProcessDefinitionController(BpmnProcessDefinitionService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DefinitionResponse create(
            @RequestBody CreateRequest req,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return service.create(req, tenant(principal));
    }

    @GetMapping
    public List<DefinitionResponse> list(
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return service.list(tenant(principal), status);
    }

    @GetMapping("/{id}")
    public DefinitionResponse get(
            @PathVariable String id,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return service.get(id, tenant(principal));
    }

    @PutMapping("/{id}")
    public DefinitionResponse update(
            @PathVariable String id,
            @RequestBody UpdateRequest req,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return service.update(id, tenant(principal), req);
    }

    @PostMapping("/{id}/deploy")
    public DeployResponse deploy(
            @PathVariable String id,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return service.deploy(id, tenant(principal));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable String id,
            @AuthenticationPrincipal TokenPrincipal principal) {
        service.delete(id, tenant(principal));
    }

    private static String tenant(TokenPrincipal principal) {
        return principal != null && principal.tenantId() != null ? principal.tenantId() : DEFAULT_TENANT;
    }
}
