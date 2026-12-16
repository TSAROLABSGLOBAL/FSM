-- Optional Task Details panes per task definition, and the materials reserved for a task.

-- Which optional Task Details panes are shown for a task definition (BPMN user-task id).
-- Tasks whose task_definition_id has no rows here show none of the optional panes.
-- pane_key values: 'inventory-device' (Inventory Devices), 'faulty-device' (Faulty Device(s)),
-- 'reserve-material' (Reserve Materials).

CREATE TABLE task_definition_detail_panes (
    id                  VARCHAR(24)  PRIMARY KEY,
    task_definition_id  VARCHAR(128) NOT NULL,
    pane_key            VARCHAR(64)  NOT NULL,
    display_order       INTEGER      NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_task_definition_detail_panes UNIQUE (task_definition_id, pane_key)
);

CREATE INDEX idx_task_definition_detail_panes_def ON task_definition_detail_panes (task_definition_id);

INSERT INTO task_definition_detail_panes (id, task_definition_id, pane_key, display_order) VALUES
  ('b00000000000000000000001', 'fiber-install',       'inventory-device', 0),
  ('b00000000000000000000002', 'repair_equipment',    'faulty-device',    0),
  ('b00000000000000000000003', 'feasibility-step-3',  'inventory-device', 0),
  ('b00000000000000000000004', 'feasibility-step-2',  'inventory-device', 0),
  ('b00000000000000000000005', 'feasibility-step-1',  'inventory-device', 0),
  ('b00000000000000000000006', 'Task_MinorRepair',    'reserve-material', 0),
  ('b00000000000000000000007', 'Task_RoofInspection', 'reserve-material', 0),
  ('b00000000000000000000008', 'Task_LeakTriage',     'reserve-material', 0),
  ('b00000000000000000000009', 'Task_LeakMitigation', 'reserve-material', 0);

-- Materials reserved for a task in the Material Inventory (inventory stub material-stock API).
-- The task id is the inventory reservation number. Inventory remains the system of record for
-- quantities; WFM stores a snapshot of each reserved line so the Reserve Materials pane and the
-- Task Information material links survive a reload.

CREATE TABLE task_materials (
    id                  VARCHAR(24)   PRIMARY KEY,
    task_instance_id    VARCHAR(24)   NOT NULL REFERENCES task_instances (id) ON DELETE CASCADE,
    reservation_number  VARCHAR(64)   NOT NULL,
    material_id         VARCHAR(32)   NOT NULL,
    material_name       VARCHAR(256),
    pack_size           VARCHAR(64),
    manufacturer        VARCHAR(128),
    specifications      VARCHAR(1024),
    reserved_quantity   INTEGER       NOT NULL DEFAULT 0,
    confirmed_quantity  INTEGER       NOT NULL DEFAULT 0,
    available_quantity  INTEGER,
    status              VARCHAR(32)   NOT NULL,
    created_at          TIMESTAMPTZ   NOT NULL,
    updated_at          TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uq_task_materials_task_material UNIQUE (task_instance_id, material_id),
    CONSTRAINT ck_task_materials_reserved_non_negative CHECK (reserved_quantity >= 0),
    CONSTRAINT ck_task_materials_confirmed_non_negative CHECK (confirmed_quantity >= 0)
);

CREATE INDEX idx_task_materials_task ON task_materials (task_instance_id);
