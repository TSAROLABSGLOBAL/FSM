package com.wfm.integrated.process.closure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Per-gate feature flags for task/WO closure. Master {@code enabled=false} keeps legacy
 * completeTask behaviour; enable incrementally per environment.
 */
@ConfigurationProperties(prefix = "wfm.fsm.closure")
public record ClosurePolicyProperties(
        @DefaultValue("false") boolean enabled,
        /** Re-check mandatory evidence (still respects {@code wfm.fsm.evidence.validation-enabled}). */
        @DefaultValue("true") boolean requireEvidence,
        /** Require AI PASS or manual approve when evidence-audit is enabled. */
        @DefaultValue("true") boolean requireAuditClearance,
        /** All reserved assets must be installed, returned, released, or unavailable. */
        @DefaultValue("false") boolean requireAssetsReconciled,
        /** Inventory sync must be synced/skipped when inventory provider is enabled. */
        @DefaultValue("true") boolean requireInventorySync,
        /** Process/order close only when every sibling task is terminal (incl. waived). */
        @DefaultValue("true") boolean requireSiblingTasksTerminal,
        /** Treat status {@code waived} as terminal for process/order close. */
        @DefaultValue("true") boolean allowWaivedTasks,
        /**
         * Require linked, passed external test results before acceptance-task or work-order
         * closure. Off by default so existing closure behaviour is unchanged.
         */
        @DefaultValue("false") boolean requireExternalResults) {}
