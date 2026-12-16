"use client"

import React, { useEffect, useState } from 'react';
import dynamic from 'next/dynamic';
import { AppShell } from '@/components/app-shell';
import { processApiService, Process, ProcessCreate, ProcessUpdate, bpmnDefinitionApiService, BpmnProcessDefinition } from '@/services/processApi';
import { orderService } from '@/lib/order-service';
import { isBpmnDesignerOnly } from '@/lib/designer-mode';
import { useToast } from '@/hooks/use-toast';
import { ProcessNameEditor } from '../../../components/modelling/ProcessNameEditor';
import { TemplateModal } from '../../../components/modelling/TemplateModal';
import { ImportModal } from '../../../components/modelling/ImportModal';

// Dynamic imports for components
const BpmnModelerComponent = dynamic(
  () => import('@/components/modelling/BpmnModeler'),
  { 
    ssr: false,
    loading: () => <div className="flex items-center justify-center h-96">Loading BPMN Editor...</div>
  }
);

type LinearTaskSpec = { id: string; name: string };

function buildLinearBpmnXml(
  definitionsId: string,
  processId: string,
  processName: string,
  startEventId: string,
  startName: string,
  tasks: LinearTaskSpec[],
  endEventId: string,
  endName: string,
  targetNamespace: string,
): string {
  const sequence = [startEventId, ...tasks.map((task) => task.id), endEventId];
  const processLines: string[] = [
    `<?xml version="1.0" encoding="UTF-8"?>`,
    `<bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"`,
    `  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"`,
    `  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"`,
    `  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"`,
    `  id="${definitionsId}"`,
    `  targetNamespace="${targetNamespace}">`,
    `  <bpmn:process id="${processId}" name="${processName}" isExecutable="true">`,
    `    <bpmn:startEvent id="${startEventId}" name="${startName}">`,
    `      <bpmn:outgoing>Flow_1</bpmn:outgoing>`,
    `    </bpmn:startEvent>`,
  ];

  tasks.forEach((task, index) => {
    processLines.push(
      `    <bpmn:userTask id="${task.id}" name="${task.name}">`,
      `      <bpmn:incoming>Flow_${index + 1}</bpmn:incoming>`,
      `      <bpmn:outgoing>Flow_${index + 2}</bpmn:outgoing>`,
      `    </bpmn:userTask>`,
    );
  });

  processLines.push(
    `    <bpmn:endEvent id="${endEventId}" name="${endName}">`,
    `      <bpmn:incoming>Flow_${tasks.length + 1}</bpmn:incoming>`,
    `    </bpmn:endEvent>`,
  );
  for (let i = 0; i < sequence.length - 1; i += 1) {
    processLines.push(
      `    <bpmn:sequenceFlow id="Flow_${i + 1}" sourceRef="${sequence[i]}" targetRef="${sequence[i + 1]}"/>`,
    );
  }
  processLines.push(
    `  </bpmn:process>`,
    `  <bpmndi:BPMNDiagram id="BPMNDiagram_${processId}">`,
    `    <bpmndi:BPMNPlane id="BPMNPlane_${processId}" bpmnElement="${processId}">`,
  );

  const centerY = 200;
  let x = 160;
  processLines.push(
    `      <bpmndi:BPMNShape id="Shape_${startEventId}" bpmnElement="${startEventId}">`,
    `        <dc:Bounds x="${x}" y="${centerY - 18}" width="36" height="36"/>`,
    `      </bpmndi:BPMNShape>`,
  );
  x += 110;
  tasks.forEach((task) => {
    processLines.push(
      `      <bpmndi:BPMNShape id="Shape_${task.id}" bpmnElement="${task.id}">`,
      `        <dc:Bounds x="${x}" y="${centerY - 40}" width="170" height="80"/>`,
      `      </bpmndi:BPMNShape>`,
    );
    x += 230;
  });
  processLines.push(
    `      <bpmndi:BPMNShape id="Shape_${endEventId}" bpmnElement="${endEventId}">`,
    `        <dc:Bounds x="${x}" y="${centerY - 18}" width="36" height="36"/>`,
    `      </bpmndi:BPMNShape>`,
  );

  const waypoints = [196, ...tasks.map((_, idx) => 270 + idx * 230), x];
  for (let i = 0; i < sequence.length - 1; i += 1) {
    processLines.push(
      `      <bpmndi:BPMNEdge id="Edge_Flow_${i + 1}" bpmnElement="Flow_${i + 1}">`,
      `        <di:waypoint x="${waypoints[i]}" y="${centerY}"/>`,
      `        <di:waypoint x="${waypoints[i + 1]}" y="${centerY}"/>`,
      `      </bpmndi:BPMNEdge>`,
    );
  }
  processLines.push(
    `    </bpmndi:BPMNPlane>`,
    `  </bpmndi:BPMNDiagram>`,
    `</bpmn:definitions>`,
  );

  return processLines.join('\n');
}

function buildLinearFallbackProcess(args: {
  id: string;
  name: string;
  description: string;
  category: string;
  tags: string[];
  metadata: Record<string, unknown>;
  startEventId: string;
  startName: string;
  tasks: LinearTaskSpec[];
  endEventId: string;
  endName: string;
  namespace: string;
}): Process {
  return {
    id: args.id,
    name: args.name,
    description: args.description,
    bpmn_xml: buildLinearBpmnXml(
      `Definitions_${args.id}`,
      args.id,
      args.name,
      args.startEventId,
      args.startName,
      args.tasks,
      args.endEventId,
      args.endName,
      args.namespace,
    ),
    process_id: args.id,
    process_name: args.name,
    version: '1.0.0',
    category: args.category,
    tags: args.tags,
    metadata: { predefined: true, ...args.metadata },
    status: 'active',
    created_by: 'system',
    tenant_id: 'default',
    created_at: '',
    updated_at: '',
    task_count: 0,
    gateway_count: 0,
    event_count: 0,
    flow_count: 0,
    complexity_score: 0,
    estimated_duration: 0,
    task_types: [],
    gateway_types: [],
    event_types: [],
  };
}

const FALLBACK_PREDEFINED_PROCESSES: Process[] = [
  {
    id: 'roofing_inspection_repair',
    name: 'Roofing Inspection and Repair',
    description: 'Standard roofing inspection followed by minor repair and closure',
    bpmn_xml: `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
  id="Definitions_RoofingInspectionRepair"
  targetNamespace="http://wfm/roofing">
  <bpmn:process id="roofing_inspection_repair" name="Roofing Inspection and Repair" isExecutable="true">
    <bpmn:startEvent id="StartEvent_RoofingInspection" name="Order Received">
      <bpmn:outgoing>Flow_Inspect_1</bpmn:outgoing>
    </bpmn:startEvent>
    <bpmn:userTask id="Task_RoofInspection" name="Perform Roof Inspection">
      <bpmn:incoming>Flow_Inspect_1</bpmn:incoming>
      <bpmn:outgoing>Flow_Inspect_2</bpmn:outgoing>
    </bpmn:userTask>
    <bpmn:userTask id="Task_MinorRepair" name="Complete Minor Repair">
      <bpmn:incoming>Flow_Inspect_2</bpmn:incoming>
      <bpmn:outgoing>Flow_Inspect_3</bpmn:outgoing>
    </bpmn:userTask>
    <bpmn:userTask id="Task_CloseInspectionRepair" name="Quality Check and Close">
      <bpmn:incoming>Flow_Inspect_3</bpmn:incoming>
      <bpmn:outgoing>Flow_Inspect_4</bpmn:outgoing>
    </bpmn:userTask>
    <bpmn:endEvent id="EndEvent_InspectionRepair" name="Inspection Repair Completed">
      <bpmn:incoming>Flow_Inspect_4</bpmn:incoming>
    </bpmn:endEvent>
    <bpmn:sequenceFlow id="Flow_Inspect_1" sourceRef="StartEvent_RoofingInspection" targetRef="Task_RoofInspection"/>
    <bpmn:sequenceFlow id="Flow_Inspect_2" sourceRef="Task_RoofInspection" targetRef="Task_MinorRepair"/>
    <bpmn:sequenceFlow id="Flow_Inspect_3" sourceRef="Task_MinorRepair" targetRef="Task_CloseInspectionRepair"/>
    <bpmn:sequenceFlow id="Flow_Inspect_4" sourceRef="Task_CloseInspectionRepair" targetRef="EndEvent_InspectionRepair"/>
  </bpmn:process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_RoofingInspectionRepair">
    <bpmndi:BPMNPlane id="BPMNPlane_RoofingInspectionRepair" bpmnElement="roofing_inspection_repair">
      <bpmndi:BPMNShape id="Shape_StartEvent_RoofingInspection" bpmnElement="StartEvent_RoofingInspection">
        <dc:Bounds x="160" y="182" width="36" height="36"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Task_RoofInspection" bpmnElement="Task_RoofInspection">
        <dc:Bounds x="250" y="160" width="140" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Task_MinorRepair" bpmnElement="Task_MinorRepair">
        <dc:Bounds x="450" y="160" width="140" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Task_CloseInspectionRepair" bpmnElement="Task_CloseInspectionRepair">
        <dc:Bounds x="650" y="160" width="160" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_EndEvent_InspectionRepair" bpmnElement="EndEvent_InspectionRepair">
        <dc:Bounds x="870" y="182" width="36" height="36"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="Edge_Flow_Inspect_1" bpmnElement="Flow_Inspect_1">
        <di:waypoint x="196" y="200"/>
        <di:waypoint x="250" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Flow_Inspect_2" bpmnElement="Flow_Inspect_2">
        <di:waypoint x="390" y="200"/>
        <di:waypoint x="450" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Flow_Inspect_3" bpmnElement="Flow_Inspect_3">
        <di:waypoint x="590" y="200"/>
        <di:waypoint x="650" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Flow_Inspect_4" bpmnElement="Flow_Inspect_4">
        <di:waypoint x="810" y="200"/>
        <di:waypoint x="870" y="200"/>
      </bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</bpmn:definitions>`,
    process_id: 'roofing_inspection_repair',
    process_name: 'Roofing Inspection and Repair',
    version: '1.0.0',
    category: 'Roofing',
    tags: ['roofing', 'inspection_repair'],
    metadata: { predefined: true, service_subtype: 'inspection_repair' },
    status: 'active',
    created_by: 'system',
    tenant_id: 'default',
    created_at: '',
    updated_at: '',
    task_count: 0,
    gateway_count: 0,
    event_count: 0,
    flow_count: 0,
    complexity_score: 0,
    estimated_duration: 0,
    task_types: [],
    gateway_types: [],
    event_types: [],
  },
  {
    id: 'roofing_emergency_leak',
    name: 'Roofing Emergency Leak',
    description: 'Emergency leak triage, mitigation, and permanent-fix scheduling',
    bpmn_xml: `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
  id="Definitions_RoofingEmergencyLeak"
  targetNamespace="http://wfm/roofing">
  <bpmn:process id="roofing_emergency_leak" name="Roofing Emergency Leak Response" isExecutable="true">
    <bpmn:startEvent id="StartEvent_EmergencyLeak" name="Emergency Order Received">
      <bpmn:outgoing>Flow_Emergency_1</bpmn:outgoing>
    </bpmn:startEvent>
    <bpmn:userTask id="Task_LeakTriage" name="Emergency Leak Triage">
      <bpmn:incoming>Flow_Emergency_1</bpmn:incoming>
      <bpmn:outgoing>Flow_Emergency_2</bpmn:outgoing>
    </bpmn:userTask>
    <bpmn:userTask id="Task_LeakMitigation" name="Temporary Leak Mitigation">
      <bpmn:incoming>Flow_Emergency_2</bpmn:incoming>
      <bpmn:outgoing>Flow_Emergency_3</bpmn:outgoing>
    </bpmn:userTask>
    <bpmn:userTask id="Task_SchedulePermanentFix" name="Schedule Permanent Fix">
      <bpmn:incoming>Flow_Emergency_3</bpmn:incoming>
      <bpmn:outgoing>Flow_Emergency_4</bpmn:outgoing>
    </bpmn:userTask>
    <bpmn:endEvent id="EndEvent_EmergencyLeak" name="Emergency Stabilized">
      <bpmn:incoming>Flow_Emergency_4</bpmn:incoming>
    </bpmn:endEvent>
    <bpmn:sequenceFlow id="Flow_Emergency_1" sourceRef="StartEvent_EmergencyLeak" targetRef="Task_LeakTriage"/>
    <bpmn:sequenceFlow id="Flow_Emergency_2" sourceRef="Task_LeakTriage" targetRef="Task_LeakMitigation"/>
    <bpmn:sequenceFlow id="Flow_Emergency_3" sourceRef="Task_LeakMitigation" targetRef="Task_SchedulePermanentFix"/>
    <bpmn:sequenceFlow id="Flow_Emergency_4" sourceRef="Task_SchedulePermanentFix" targetRef="EndEvent_EmergencyLeak"/>
  </bpmn:process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_RoofingEmergencyLeak">
    <bpmndi:BPMNPlane id="BPMNPlane_RoofingEmergencyLeak" bpmnElement="roofing_emergency_leak">
      <bpmndi:BPMNShape id="Shape_StartEvent_EmergencyLeak" bpmnElement="StartEvent_EmergencyLeak">
        <dc:Bounds x="160" y="182" width="36" height="36"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Task_LeakTriage" bpmnElement="Task_LeakTriage">
        <dc:Bounds x="250" y="160" width="140" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Task_LeakMitigation" bpmnElement="Task_LeakMitigation">
        <dc:Bounds x="450" y="160" width="160" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Task_SchedulePermanentFix" bpmnElement="Task_SchedulePermanentFix">
        <dc:Bounds x="670" y="160" width="160" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_EndEvent_EmergencyLeak" bpmnElement="EndEvent_EmergencyLeak">
        <dc:Bounds x="890" y="182" width="36" height="36"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="Edge_Flow_Emergency_1" bpmnElement="Flow_Emergency_1">
        <di:waypoint x="196" y="200"/>
        <di:waypoint x="250" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Flow_Emergency_2" bpmnElement="Flow_Emergency_2">
        <di:waypoint x="390" y="200"/>
        <di:waypoint x="450" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Flow_Emergency_3" bpmnElement="Flow_Emergency_3">
        <di:waypoint x="610" y="200"/>
        <di:waypoint x="670" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Flow_Emergency_4" bpmnElement="Flow_Emergency_4">
        <di:waypoint x="830" y="200"/>
        <di:waypoint x="890" y="200"/>
      </bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</bpmn:definitions>`,
    process_id: 'roofing_emergency_leak',
    process_name: 'Roofing Emergency Leak',
    version: '1.0.0',
    category: 'Roofing',
    tags: ['roofing', 'emergency_leak'],
    metadata: { predefined: true, service_subtype: 'emergency_leak' },
    status: 'active',
    created_by: 'system',
    tenant_id: 'default',
    created_at: '',
    updated_at: '',
    task_count: 0,
    gateway_count: 0,
    event_count: 0,
    flow_count: 0,
    complexity_score: 0,
    estimated_duration: 0,
    task_types: [],
    gateway_types: [],
    event_types: [],
  },
  buildLinearFallbackProcess({
    id: 'auto_collision_body_repair',
    name: 'Auto Collision Body Repair',
    description: 'Collision intake, approval, body repair, and quality handover',
    category: 'Automotive',
    tags: ['automotive', 'collision', 'body_repair'],
    metadata: { service_subtype: 'body_repair' },
    startEventId: 'StartEvent_Collision',
    startName: 'Collision Order Received',
    tasks: [
      { id: 'Task_CollisionIntakeEstimate', name: 'Collision Intake and Estimate' },
      { id: 'Task_CollisionManagerApproval', name: 'Manager Approval for Estimate' },
      { id: 'Task_CollisionBodyRepair', name: 'Body Repair and Panel Alignment' },
      { id: 'Task_CollisionRefinishQC', name: 'Refinish and Quality Check' },
    ],
    endEventId: 'EndEvent_Collision',
    endName: 'Vehicle Ready for Delivery',
    namespace: 'http://wfm/collision',
  }),
  buildLinearFallbackProcess({
    id: 'plumbing_service_repair',
    name: 'Plumbing Service Repair',
    description: 'Intake, manager approval, repair, and pressure verification for plumbing orders',
    category: 'Plumbing',
    tags: ['plumbing', 'service_repair'],
    metadata: { service_subtype: 'service_repair' },
    startEventId: 'StartEvent_Plumbing',
    startName: 'Service Request Received',
    tasks: [
      { id: 'Task_PlumbingIntakeDiagnosis', name: 'Intake and Leak Diagnosis' },
      { id: 'Task_PlumbingManagerApproval', name: 'Manager Approval to Proceed' },
      { id: 'Task_PlumbingRepair', name: 'Perform Plumbing Repair' },
      { id: 'Task_PlumbingPressureTest', name: 'Pressure Test and Verification' },
    ],
    endEventId: 'EndEvent_Plumbing',
    endName: 'Plumbing Job Closed',
    namespace: 'http://wfm/plumbing',
  }),
  buildLinearFallbackProcess({
    id: 'hvac_maintenance_cycle',
    name: 'HVAC Maintenance Cycle',
    description: 'Inspection, servicing, and performance validation',
    category: 'HVAC',
    tags: ['hvac', 'maintenance'],
    metadata: { service_subtype: 'maintenance' },
    startEventId: 'StartEvent_Hvac',
    startName: 'Maintenance Request Received',
    tasks: [
      { id: 'Task_HvacSystemInspection', name: 'HVAC System Inspection' },
      { id: 'Task_HvacFilterCoilService', name: 'Filter and Coil Service' },
      { id: 'Task_HvacPerformanceValidation', name: 'Performance Validation' },
    ],
    endEventId: 'EndEvent_Hvac',
    endName: 'HVAC Service Completed',
    namespace: 'http://wfm/hvac',
  }),
  buildLinearFallbackProcess({
    id: 'electrical_install_repair',
    name: 'Electrical Install and Repair',
    description: 'Safety assessment, repair/install execution, and compliance checks',
    category: 'Electrical',
    tags: ['electrical', 'install_or_repair'],
    metadata: { service_subtype: 'install_or_repair' },
    startEventId: 'StartEvent_Electrical',
    startName: 'Electrical Request Received',
    tasks: [
      { id: 'Task_ElectricalSafetyAssessment', name: 'Safety Assessment' },
      { id: 'Task_ElectricalInstallRepair', name: 'Install or Repair Electrical Components' },
      { id: 'Task_ElectricalLoadTest', name: 'Load Test and Compliance Check' },
    ],
    endEventId: 'EndEvent_Electrical',
    endName: 'Electrical Work Completed',
    namespace: 'http://wfm/electrical',
  }),
  buildLinearFallbackProcess({
    id: 'veterinary_wellness_visit',
    name: 'Veterinary Wellness Visit',
    description: 'Triage, exam/treatment, and follow-up planning',
    category: 'Veterinary',
    tags: ['veterinary', 'wellness_visit'],
    metadata: { service_subtype: 'wellness_visit' },
    startEventId: 'StartEvent_Vet',
    startName: 'Wellness Visit Requested',
    tasks: [
      { id: 'Task_VetIntakeTriage', name: 'Pet Intake and Triage' },
      { id: 'Task_VetExamTreatment', name: 'Exam and Preventive Treatment' },
      { id: 'Task_VetFollowupPlan', name: 'Follow-up Plan and Owner Guidance' },
    ],
    endEventId: 'EndEvent_Vet',
    endName: 'Visit Completed',
    namespace: 'http://wfm/veterinary',
  }),
  buildLinearFallbackProcess({
    id: 'fiber_installation',
    name: 'Fiber Installation',
    description:
      'FTTH broadband install: site survey, drop/ONT, activation, and customer handover',
    category: 'Broadband',
    tags: ['telecom', 'fiber', 'installation', 'ftth'],
    metadata: { predefined: true, service_subtype: 'installation' },
    startEventId: 'StartEvent_FiberInstall',
    startName: 'Broadband Order Received',
    tasks: [
      { id: 'Task_SiteSurvey', name: 'Site Survey' },
      { id: 'Task_OntInstall', name: 'Drop Cable and ONT Install' },
      { id: 'Task_LineActivation', name: 'Line Test and Activation' },
      { id: 'Task_CustomerHandover', name: 'Customer Handover' },
    ],
    endEventId: 'EndEvent_FiberInstall',
    endName: 'Service Live',
    namespace: 'http://wfm/fiber',
  }),
];

function processKeyFromXml(xml: string): string | undefined {
  const match = xml.match(/<bpmn:process\b[^>]*\bid="([^"]+)"/);
  return match?.[1];
}

function slugProcessKey(name: string): string {
  return (name || 'custom_process')
    .toLowerCase()
    .replace(/\s+/g, '_')
    .replace(/[^a-z0-9_]/g, '');
}

export default function NewProcessPage() {
  const { toast } = useToast();
  const [showBpmnEditor, setShowBpmnEditor] = useState(false);
  const [processName, setProcessName] = useState('New Process');
  const [isDirty, setIsDirty] = useState(false);
  const [showTemplateModal, setShowTemplateModal] = useState(false);
  const [showImportModal, setShowImportModal] = useState(false);
  const [importedXml, setImportedXml] = useState<string>('');
  const [selectedProcess, setSelectedProcess] = useState<Process | null>(null);
  const [predefinedProcesses, setPredefinedProcesses] = useState<Process[]>([]);
  const [loadingPredefined, setLoadingPredefined] = useState(false);
  const [savedDefinition, setSavedDefinition] = useState<BpmnProcessDefinition | null>(null);
  const [deploying, setDeploying] = useState(false);
  const [creatingOrder, setCreatingOrder] = useState(false);

  useEffect(() => {
    const loadPredefined = async () => {
      setLoadingPredefined(true);
      try {
        // Prefer active BPMN catalogue definitions (Process Definitions page) as the
        // default predefined list, then merge legacy Spiff/demo templates.
        const [defs, response] = await Promise.all([
          bpmnDefinitionApiService.list().catch(() => [] as BpmnProcessDefinition[]),
          processApiService.listProcesses({ limit: 200 }),
        ]);

        const preferredKeys = [
          'fsm_activity_routed',
          'fiber_equipment_replacement',
          'fiber_installation',
        ];
        const knownIds = new Set([
          ...preferredKeys,
          'roofing_inspection_repair',
          'roofing_emergency_leak',
          'auto_collision_body_repair',
          'plumbing_service_repair',
          'hvac_maintenance_cycle',
          'electrical_install_repair',
          'veterinary_wellness_visit',
        ]);

        const fromDefinitions: Process[] = (defs || [])
          .filter((d) => d.status === 'active' || d.status === 'draft')
          .map((d) => ({
            id: d.process_key,
            name: d.name,
            description: d.description || '',
            bpmn_xml: d.bpmn_xml,
            process_id: d.process_key,
            process_name: d.name,
            version: d.version || '1.0',
            category: d.category || 'General',
            tags: d.tags || [],
            metadata: {
              predefined: true,
              ...(d.metadata || {}),
              definition_id: d.id,
              definition_status: d.status,
            },
            status: d.status === 'active' ? 'active' : 'draft',
            created_by: d.created_by || 'catalogue',
            tenant_id: d.tenant_id || 'default',
            created_at: d.created_at || '',
            updated_at: d.updated_at || '',
            task_count: d.parsed_tasks?.length ?? 0,
            gateway_count: 0,
            event_count: 0,
            flow_count: 0,
            complexity_score: 0,
            estimated_duration: 0,
            task_types: [],
            gateway_types: [],
            event_types: [],
          }));

        const data = response.data || [];
        const fromLegacy = data.filter((p: Process) => {
          const pid = p.process_id || p.id;
          return knownIds.has(pid) || p?.metadata?.predefined === true;
        });

        const byKey = new Map<string, Process>();
        for (const p of [...fromLegacy, ...FALLBACK_PREDEFINED_PROCESSES]) {
          const key = p.process_id || p.id;
          if (key && !byKey.has(key)) byKey.set(key, p);
        }
        // Catalogue definitions win (real executable BPMN + diagram).
        for (const p of fromDefinitions) {
          const key = p.process_id || p.id;
          if (key) byKey.set(key, p);
        }

        const merged = Array.from(byKey.values()).sort((a, b) => {
          const ka = a.process_id || a.id;
          const kb = b.process_id || b.id;
          const ia = preferredKeys.indexOf(ka);
          const ib = preferredKeys.indexOf(kb);
          if (ia !== -1 || ib !== -1) {
            return (ia === -1 ? 999 : ia) - (ib === -1 ? 999 : ib);
          }
          return (a.name || '').localeCompare(b.name || '');
        });

        setPredefinedProcesses(merged.length > 0 ? merged : FALLBACK_PREDEFINED_PROCESSES);
      } catch {
        setPredefinedProcesses(FALLBACK_PREDEFINED_PROCESSES);
      } finally {
        setLoadingPredefined(false);
      }
    };
    loadPredefined();
  }, []);

  const handleCreateNewProcess = () => {
    setProcessName('New Process');
    setSelectedProcess(null);
    setImportedXml('');
    setSavedDefinition(null);
    setShowBpmnEditor(true);
  };

  const handleCreateFromTemplate = () => {
    setShowTemplateModal(true);
  };

  const handleImport = () => {
    setShowImportModal(true);
  };

  const handleImportComplete = (xml: string, filename?: string) => {
    setProcessName(filename || 'Imported Process');
    setImportedXml(xml);
    setSelectedProcess(null);
    setSavedDefinition(null);
    setShowBpmnEditor(true);
  };

  async function loadExistingDefinition(processKey: string) {
    try {
      const defs = await bpmnDefinitionApiService.list();
      const existing = defs.find((d) => d.process_key === processKey);
      setSavedDefinition(existing ?? null);
    } catch {
      setSavedDefinition(null);
    }
  }

  const handleOpenPredefined = async (process: Process) => {
    try {
      const hasXml = !!process.bpmn_xml?.trim();
      const processId = process.id || (process as any)._id || process.process_id;
      let full = process;
      if (!hasXml && processId) {
        const response = await processApiService.getProcess(processId);
        if (response.data) full = response.data;
      }
      setSelectedProcess(full);
      setProcessName(full.name || process.name);
      setImportedXml(full.bpmn_xml || process.bpmn_xml || '');
      setShowBpmnEditor(true);
      setIsDirty(false);
      const key = full.process_id || full.id || process.process_id || process.id;
      if (key) void loadExistingDefinition(key);
    } catch (err) {
      toast({
        title: 'Error',
        description: err instanceof Error ? err.message : 'Failed to load predefined process.',
        variant: 'destructive',
      });
    }
  };

  const handleSaveProcess = async (xml: string) => {
    if (!processName.trim()) {
      toast({
        title: 'Validation Error',
        description: 'Process name cannot be empty.',
        variant: 'destructive',
      });
      return;
    }

    const processKey =
      selectedProcess?.process_id ||
      selectedProcess?.id ||
      processKeyFromXml(xml) ||
      slugProcessKey(processName);

    try {
      const defs = await bpmnDefinitionApiService.list();
      const existing = defs.find((d) => d.process_key === processKey);
      const saved = existing
        ? await bpmnDefinitionApiService.update(existing.id, {
            bpmn_xml: xml,
            name: processName,
            description: selectedProcess?.description,
          })
        : await bpmnDefinitionApiService.create({
            name: processName,
            description:
              selectedProcess?.description || 'Process created from BPMN editor',
            process_key: processKey,
            bpmn_xml: xml,
            category: selectedProcess?.category || 'broadband',
            tags: selectedProcess?.tags,
            created_by: 'current_user',
          });

      toast({
        title: 'Saved to database',
        description: `Draft '${processKey}' with ${saved.parsed_tasks?.length ?? 0} task(s). Click Deploy to activate it.`,
      });
      setSavedDefinition(saved);
    } catch (err) {
      toast({
        title: 'Error Saving Process',
        description: err instanceof Error ? err.message : 'Failed to save to WFMBackend.',
        variant: 'destructive',
      });
      throw err;
    }

    try {
      if (selectedProcess) {
        const processId =
          selectedProcess.id || (selectedProcess as any)._id || selectedProcess.process_id;
        if (processId) {
          const updateData: ProcessUpdate = {
            name: processName,
            description: selectedProcess.description || 'Updated predefined process',
            bpmn_xml: xml,
            metadata: selectedProcess.metadata || {},
          };
          await processApiService.updateProcess(processId, updateData);
        }
      } else {
        const processData: ProcessCreate = {
          name: processName,
          description: 'Process created from BPMN editor',
          bpmn_xml: xml,
          version: '1.0.0',
          category: selectedProcess?.category || 'General',
          tags: selectedProcess?.tags || ['bpmn', 'workflow'],
          metadata: {},
          created_by: 'current_user',
          tenant_id: 'default',
        };
        await processApiService.createProcess(processData, 'current_user');
      }
    } catch {
      // Optional Spiff/wfmProcess persist — WFMBackend is the source of truth for execution
    }

    setIsDirty(false);
  };

  async function handleDeploy() {
    if (!savedDefinition) return;
    setDeploying(true);
    try {
      const resp = await bpmnDefinitionApiService.deploy(savedDefinition.id);
      const updated = { ...savedDefinition, status: 'active' as const, parsed_tasks: resp.parsed_tasks };
      setSavedDefinition(updated);
      toast({
        title: 'Deployed',
        description: `${resp.parsed_tasks.length} task(s) are now active. Click Create work order to apply them.`,
      });
    } catch (e: unknown) {
      toast({ title: 'Deploy failed', description: String(e), variant: 'destructive' });
    } finally {
      setDeploying(false);
    }
  }

  function demoPayloadForProcessKey(processKey: string): Record<string, unknown> {
    if (processKey === 'fiber_installation') {
      return {
        category: 'broadband',
        serviceType: 'fiber',
        serviceSubtype: 'installation',
        customer: 'Thornton Family',
        address: '42 Oak Lane, Springfield',
      };
    }
    if (
      processKey === 'fiber_equipment_replacement' ||
      processKey === 'OntCpeFailure' ||
      processKey === 'ontcpefailure'
    ) {
      return {
        category: 'OntCpeFailure',
        serviceType: 'Fault',
        serviceSubtype: 'replacement',
        customer: 'Jane Doe',
        address: '233 S Wacker Dr, Chicago',
        location: { lat: 41.8789, lng: -87.6359 },
      };
    }
    if (processKey === 'fsm_activity_routed') {
      return {
        category: 'broadband',
        serviceType: 'fiber',
        serviceSubtype: 'installation',
        customer: 'Activity Routed Demo',
        address: '233 S Wacker Dr, Chicago',
      };
    }
    const [head, ...rest] = processKey.split('_');
    return {
      category: head || processKey,
      serviceType: head || processKey,
      serviceSubtype: rest.join('_') || 'field',
    };
  }

  async function handleCreateWorkOrder() {
    if (!savedDefinition) return;
    setCreatingOrder(true);
    try {
      const order = await orderService.createOrder({
        external_id: `demo-${savedDefinition.process_key}-${Date.now()}`,
        source: 'demo',
        description: `${savedDefinition.name} — 42 Oak Lane, Springfield`,
        payload: demoPayloadForProcessKey(savedDefinition.process_key),
        priority: 'high',
        customer_id: 'demo-customer-thornton',
        tenant_id: 'default',
      });
      toast({
        title: 'Work order created',
        description: `${savedDefinition.parsed_tasks?.length ?? 0} BPMN task(s) applied.`,
      });
      const href = isBpmnDesignerOnly()
        ? `http://localhost:3000/orders/${order.id}`
        : `/orders/${order.id}`;
      window.open(href, '_blank', 'noopener,noreferrer');
    } catch (e: unknown) {
      toast({
        title: 'Failed to create work order',
        description: String(e),
        variant: 'destructive',
      });
    } finally {
      setCreatingOrder(false);
    }
  }

  if (showBpmnEditor) {
    return (
      <AppShell title="New Process" subtitle="Create a new business process">
        <div className="bg-white shadow rounded-lg p-6">
          <div className="flex items-center justify-between mb-6">
            <ProcessNameEditor
              name={processName}
              onSave={(newName) => {
                setProcessName(newName);
                setIsDirty(true);
              }}
              isDirty={isDirty}
            />
            <div className="flex items-center gap-3">
              <a
                href="/modelling/definitions"
                className="text-blue-600 hover:text-blue-800 text-sm font-medium"
              >
                Process Definitions →
              </a>
              <button
                onClick={() => setShowBpmnEditor(false)}
                className="text-gray-500 hover:text-gray-700 text-sm"
              >
                ← Back
              </button>
            </div>
          </div>
          {savedDefinition ? (
            <div
              className={`mb-4 rounded-lg border px-4 py-3 text-sm ${
                savedDefinition.status === 'active'
                  ? 'border-green-200 bg-green-50 text-green-900'
                  : 'border-amber-200 bg-amber-50 text-amber-900'
              }`}
            >
              {savedDefinition.status === 'active' ? (
                <p>
                  <strong>Deployed.</strong> This process is active. Click{' '}
                  <strong>Create work order</strong> in the toolbar to generate the field tasks.
                </p>
              ) : (
                <p>
                  <strong>Saved as draft.</strong> Click <strong>Deploy</strong> in the toolbar to
                  activate it. New work orders will not use these tasks until you deploy.
                </p>
              )}
            </div>
          ) : (
            <div className="mb-4 rounded-lg border border-blue-200 bg-blue-50 px-4 py-3 text-sm text-blue-900">
              <strong>Next steps:</strong> Save → Deploy → Create work order. Those buttons are in
              the toolbar above the diagram.
            </div>
          )}
          <BpmnModelerComponent
            onSave={handleSaveProcess}
            onClose={() => setShowBpmnEditor(false)}
            autoCreateDiagram={!importedXml}
            initialXml={importedXml}
            onDirtyChange={setIsDirty}
            isDirty={isDirty}
            onDeploy={handleDeploy}
            canDeploy={!!savedDefinition}
            deploying={deploying}
            onCreateWorkOrder={handleCreateWorkOrder}
            canCreateWorkOrder={savedDefinition?.status === 'active'}
            creatingOrder={creatingOrder}
          />
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell title="New Process" subtitle="Create a new business process">
      <div className="bg-white shadow rounded-lg p-6">
        <div className="text-center">
          <div className="text-gray-500 mb-4">
            <svg className="mx-auto h-12 w-12" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z" />
            </svg>
          </div>
          <h3 className="text-lg font-medium text-gray-900 mb-2">
            Create New FSM Process
          </h3>
          <p className="text-gray-500 mb-6">
            Design field service workflows and business processes using our visual process designer
          </p>
          <div className="space-x-4">
            <button 
              onClick={handleCreateNewProcess}
              className="bg-blue-600 hover:bg-blue-700 text-white font-medium py-2 px-4 rounded"
            >
              Create from Scratch
            </button>
            <button 
              onClick={handleCreateFromTemplate}
              className="bg-green-600 hover:bg-green-700 text-white font-medium py-2 px-4 rounded"
            >
              Create from Template
            </button>
            <button 
              onClick={handleImport}
              className="bg-purple-600 hover:bg-purple-700 text-white font-medium py-2 px-4 rounded"
            >
              Import
            </button>
          </div>
        </div>
      </div>

      <div className="bg-white shadow rounded-lg p-6 mt-6">
        <h3 className="text-lg font-medium text-gray-900 mb-2">Predefined Processes</h3>
        <p className="text-sm text-gray-500 mb-4">
          Defaults include active Process Definitions (e.g.{' '}
          <strong>FSM activity-routed</strong>, <strong>Fiber equipment replacement</strong>).
          Open one to edit, then Deploy / Create work order from Process Definitions.
        </p>
        {loadingPredefined ? (
          <p className="text-sm text-gray-500">Loading predefined processes...</p>
        ) : predefinedProcesses.length === 0 ? (
          <p className="text-sm text-gray-500">No predefined processes found.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full divide-y divide-gray-200">
              <thead className="bg-gray-50">
                <tr>
                  <th className="px-4 py-2 text-left text-xs font-medium text-gray-500 uppercase">Name</th>
                  <th className="px-4 py-2 text-left text-xs font-medium text-gray-500 uppercase">Process ID</th>
                  <th className="px-4 py-2 text-left text-xs font-medium text-gray-500 uppercase">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-200">
                {predefinedProcesses.map((process, idx) => (
                  <tr key={process.id || process.process_id || `${process.name}-${idx}`}>
                    <td className="px-4 py-2 text-sm text-gray-900">{process.name}</td>
                    <td className="px-4 py-2 text-sm text-gray-600">{process.process_id}</td>
                    <td className="px-4 py-2 text-sm">
                      <button
                        onClick={() => handleOpenPredefined(process)}
                        className="text-blue-600 hover:text-blue-700 underline"
                      >
                        View / Edit
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      
      {/* Template Modal */}
      <TemplateModal
        isOpen={showTemplateModal}
        onClose={() => setShowTemplateModal(false)}
      />
      
      {/* Import Modal */}
      <ImportModal
        isOpen={showImportModal}
        onClose={() => setShowImportModal(false)}
        onImport={handleImportComplete}
      />
    </AppShell>
  );
}
