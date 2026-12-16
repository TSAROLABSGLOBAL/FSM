package com.wfm.integrated.bpmndefinition;

import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.CreateRequest;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.DefinitionResponse;
import com.wfm.integrated.bpmndefinition.IndustryPackDescriptor.PackProcess;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.InstallRequest;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.InstallResponse;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.PackDetail;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.PackProcessSummary;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.PackSummary;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.util.IdGenerator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IndustryPackService {

    private final IndustryPackCatalog catalog;
    private final BpmnProcessDefinitionService definitionService;
    private final BpmnProcessDefinitionRepository definitionRepository;

    public IndustryPackService(
            IndustryPackCatalog catalog,
            BpmnProcessDefinitionService definitionService,
            BpmnProcessDefinitionRepository definitionRepository) {
        this.catalog = catalog;
        this.definitionService = definitionService;
        this.definitionRepository = definitionRepository;
    }

    public List<PackSummary> listPacks() {
        return catalog.list().stream().map(this::toSummary).toList();
    }

    public PackDetail getPack(String packId) {
        IndustryPackDescriptor pack = catalog.require(packId);
        List<PackProcessSummary> processes =
                pack.processes() == null
                        ? List.of()
                        : pack.processes().stream()
                                .map(
                                        p ->
                                                new PackProcessSummary(
                                                        p.processKey(),
                                                        p.name(),
                                                        p.description(),
                                                        p.tags()))
                                .toList();
        return new PackDetail(
                pack.id(),
                pack.name(),
                pack.description(),
                pack.industry(),
                pack.version(),
                pack.available(),
                pack.roles() != null ? pack.roles() : List.of(),
                processes);
    }

    /**
     * Clone pack BPMN definitions into the tenant. Customer then edits in the designer with
     * minimal changes — Oracle-style solution package install.
     */
    @Transactional
    public InstallResponse install(String packId, String tenantId, InstallRequest request) {
        IndustryPackDescriptor pack = catalog.require(packId);
        if (!pack.available()) {
            throw new BusinessRuleViolationException(
                    "Industry pack '" + packId + "' is not available for install yet");
        }
        if (pack.processes() == null || pack.processes().isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Industry pack '" + packId + "' has no processes to install");
        }

        boolean deploy = request != null && Boolean.TRUE.equals(request.deploy());
        String prefix =
                request != null && request.processKeyPrefix() != null
                        ? request.processKeyPrefix().trim()
                        : "";
        String installedBy =
                request != null && request.installedBy() != null && !request.installedBy().isBlank()
                        ? request.installedBy()
                        : "pack-install";

        List<DefinitionResponse> created = new ArrayList<>();
        for (PackProcess process : pack.processes()) {
            String xml = catalog.readBpmnResource(process.bpmnResource());
            if (xml == null || xml.isBlank()) {
                throw new BusinessRuleViolationException(
                        "Missing BPMN resource for process "
                                + process.processKey()
                                + ": "
                                + process.bpmnResource());
            }
            String processKey = uniqueProcessKey(tenantId, prefix + process.processKey());
            Map<String, Object> metadata = packMetadata(pack, process);

            DefinitionResponse def =
                    definitionService.create(
                            new CreateRequest(
                                    process.name(),
                                    process.description(),
                                    processKey,
                                    xml,
                                    pack.version(),
                                    pack.industry(),
                                    mergeTags(process.tags(), pack.id()),
                                    metadata,
                                    installedBy),
                            tenantId);

            if (deploy) {
                definitionService.deploy(def.id(), tenantId);
                def = definitionService.get(def.id(), tenantId);
            }
            created.add(def);
        }

        return new InstallResponse(
                pack.id(),
                tenantId,
                deploy,
                created,
                "Installed pack '"
                        + pack.id()
                        + "': "
                        + created.size()
                        + " process definition(s)"
                        + (deploy ? " (deployed)" : " (draft — edit then deploy)"));
    }

    private String uniqueProcessKey(String tenantId, String baseKey) {
        String key = baseKey;
        int attempt = 0;
        while (keyTaken(tenantId, key)) {
            attempt++;
            key = baseKey + "_v" + attempt;
            if (attempt > 50) {
                key = baseKey + "_" + IdGenerator.newId().substring(0, 8);
                break;
            }
        }
        return key;
    }

    private boolean keyTaken(String tenantId, String processKey) {
        return definitionRepository
                        .findFirstByTenantIdAndProcessKeyAndStatus(tenantId, processKey, "active")
                        .isPresent()
                || definitionRepository
                        .findFirstByTenantIdAndProcessKeyAndStatus(tenantId, processKey, "draft")
                        .isPresent();
    }

    private static Map<String, Object> packMetadata(
            IndustryPackDescriptor pack, PackProcess process) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("industryPackId", pack.id());
        meta.put("industryPackVersion", pack.version());
        meta.put("industry", pack.industry());
        meta.put("sourceProcessKey", process.processKey());
        meta.put("sourceBpmnResource", process.bpmnResource());
        if (pack.roles() != null) {
            meta.put(
                    "roles",
                    pack.roles().stream()
                            .map(r -> Map.of("id", r.id(), "label", r.label() != null ? r.label() : r.id()))
                            .toList());
        }
        return meta;
    }

    private static List<String> mergeTags(List<String> tags, String packId) {
        List<String> out = new ArrayList<>();
        if (tags != null) {
            out.addAll(tags);
        }
        if (!out.contains("pack")) {
            out.add("pack");
        }
        if (packId != null && !out.contains(packId)) {
            out.add(packId);
        }
        return out;
    }

    private PackSummary toSummary(IndustryPackDescriptor pack) {
        int count = pack.processes() != null ? pack.processes().size() : 0;
        return new PackSummary(
                pack.id(),
                pack.name(),
                pack.description(),
                pack.industry(),
                pack.version(),
                pack.available(),
                count,
                pack.roles() != null ? pack.roles() : List.of());
    }
}
