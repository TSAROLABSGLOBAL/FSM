package com.wfm.integrated.testsupport;

/**
 * Index of wfmUnified Python tests ported to Java (Phases 1–4). Add a row when a new domain
 * lands; keep {@code build.gradle.kts} JaCoCo package rules in sync.
 *
 * <pre>
 * wfmUnified (Python)                          → WFMBackend (Java)
 * ─────────────────────────────────────────────────────────────────────────────
 * tests/unit/test_shared_auth.py               → security/JwtServiceTest
 * tests/unit/test_order_api.py (health, GET)   → common/web/HealthControllerTest
 *                                              → order/web/OrderControllerTest
 * tests/unit/test_order_service.py             → order/service/OrderServiceTest
 * tests/unit/test_order_repository.py          → order/repository/OrderRepositoryTest
 * tests/unit/test_process_*.py                 → (Phase 2 — process package)
 * tests/unit/test_scheduler_*.py               → (Phase 3 — scheduler package)
 * tests/unit/test_notification_*.py            → (Phase 3 — notification package)
 * tests/unit/test_task_service.py              → (Phase 3 — task package)
 * tests/unit/test_vendor_*.py                  → vendor/service/VendorServiceTest, VendorCrudServiceTest
 * tests/integration/test_xml_ingestion_flow.py → integration/ingestion/* + integration/web/IngestControllerTest
 * tests/integration/test_process_integration.py→ (Phase 2 — process + BPMN client)
 * tests/unit/test_notification_api.py          → notification/web/NotificationControllerTest
 * tests/unit/test_notification_service.py        → notification/service/NotificationServiceTest
 * tests/unit/test_scheduler_core.py              → scheduler/engine/SchedulerEngineTest, AvailabilityCheckerTest
 * tests/unit/test_scheduler_api.py (schedule)      → scheduler/service/SchedulerServiceTest
 * tests/unit/test_scheduling_*.py                  → scheduling/service/SchedulingScoringTest, SchedulingServiceTest
 * </pre>
 */
final class PythonTestMapping {

    private PythonTestMapping() {}
}
