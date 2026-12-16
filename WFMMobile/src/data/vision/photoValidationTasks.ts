/**
 * Task definitions that render the photo validation section on task details. Required photo slots
 * still come from the backend validation profile; this registry only decides where the section
 * appears and how it is titled, so another task opts in by adding its task definition id here
 * (plus a matching profile in AIVision/assets/validation/validation-rules.json).
 */
export interface PhotoValidationTaskUi {
    title: string;
}

const PHOTO_VALIDATION_TASKS: Record<string, PhotoValidationTaskUi> = {
    'feasibility-step-1': { title: 'Required Photos' },
    'feasibility-step-2': { title: 'Required Photos' },
    'feasibility-step-3': { title: 'Required Photos' },
    capture_evidence: { title: 'Required Photos' },
    verify_equipment: { title: 'Required Photos' },
    'roofing-minor-repair': { title: 'Photo Validation' },
    'roofing-temporary-mitigation': { title: 'Photo Validation' },
    // Same tasks when created from the BPMN at runtime (task definition id is the BPMN element id).
    Task_MinorRepair: { title: 'Photo Validation' },
    Task_LeakMitigation: { title: 'Photo Validation' },
};

export function photoValidationUiFor(taskDefinitionId?: string | null): PhotoValidationTaskUi | null {
    if (!taskDefinitionId) return null;
    return PHOTO_VALIDATION_TASKS[taskDefinitionId] ?? null;
}
