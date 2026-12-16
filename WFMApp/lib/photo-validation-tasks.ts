/**
 * Task definitions that render the read-only photo validation panel in the task details modal.
 * Required photo slots still come from the backend validation profile; this registry only decides
 * where the panel appears, so another task opts in by adding its task definition id here (plus a
 * matching profile in AIVision/assets/validation/validation-rules.json). Capture actions live in
 * WFMMobile only.
 */
export interface PhotoValidationTaskUi {
  title: string;
}

const PHOTO_VALIDATION_TASKS: Record<string, PhotoValidationTaskUi> = {
  'feasibility-step-1': { title: 'Photo validation' },
  'feasibility-step-2': { title: 'Photo validation' },
  'feasibility-step-3': { title: 'Photo validation' },
  capture_evidence: { title: 'Photo validation' },
  verify_equipment: { title: 'Photo validation' },
  'roofing-minor-repair': { title: 'Photo validation' },
  'roofing-temporary-mitigation': { title: 'Photo validation' },
  // Same tasks when created from the BPMN at runtime (task definition id is the BPMN element id).
  Task_MinorRepair: { title: 'Photo validation' },
  Task_LeakMitigation: { title: 'Photo validation' },
};

export function photoValidationUiFor(taskDefinitionId?: string | null): PhotoValidationTaskUi | null {
  if (!taskDefinitionId) return null;
  return PHOTO_VALIDATION_TASKS[taskDefinitionId] ?? null;
}
