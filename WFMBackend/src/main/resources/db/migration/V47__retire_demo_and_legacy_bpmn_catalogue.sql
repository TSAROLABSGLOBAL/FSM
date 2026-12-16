-- Remove demo / legacy linear FSM catalogue clutter left after industry-pack installs.
-- Production surface keeps fsm_activity_routed and fiber_equipment_replacement.

DELETE FROM bpmn_process_definitions
WHERE tenant_id = 'default'
  AND (
      process_key IN (
          'fsm_e2e_full',
          'demo_fiber_install_full',
          'demo_fiber_install_lite',
          'demo_fsm_activity_routed',
          'fiber_install_full',
          'fiber_install_lite'
      )
      OR process_key LIKE 'demo_%'
  );
