/** BPMN designer Next.js instance (e.g. npm run dev:bpmn): narrow shell + auth on /modelling. */
export function isBpmnDesignerOnly(): boolean {
  return process.env.NEXT_PUBLIC_BPMN_DESIGNER_ONLY === "true"
}

function isModellingEnabledOnThisInstance(): boolean {
  return process.env.NEXT_PUBLIC_SHOW_MODELLING_MENU === "true"
}

export function postLoginDefaultPath(): string {
  return isBpmnDesignerOnly() ? "/modelling" : "/dashboard"
}

/** Safe in-app redirect after login; designer accepts only /modelling*. */
export function resolvePostLoginRedirect(requested: string | null | undefined): string {
  const fallback = postLoginDefaultPath()
  if (!requested || !requested.startsWith("/") || requested.startsWith("//")) {
    return fallback
  }
  if (!isModellingEnabledOnThisInstance() && requested.startsWith("/modelling")) {
    return fallback
  }
  if (isBpmnDesignerOnly() && !requested.startsWith("/modelling")) {
    return fallback
  }
  return requested
}
