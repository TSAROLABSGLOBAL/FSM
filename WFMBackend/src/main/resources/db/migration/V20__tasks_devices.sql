-- Move assigned inventory (UIM) device details out of task_instances into a dedicated table.
-- A task may have several devices assigned, each stored with its full attribute snapshot.
-- UIM remains the system of record for device state; WFM stores the assignment snapshot only.

ALTER TABLE task_instances DROP COLUMN IF EXISTS inventory_device_id;
ALTER TABLE task_instances DROP COLUMN IF EXISTS inventory_device_name;

-- Index that referenced the dropped column is removed automatically with the column,
-- but guard against environments where the column was never created.
DROP INDEX IF EXISTS idx_task_instances_inventory_device;

CREATE TABLE tasks_devices (
    id                  VARCHAR(24) PRIMARY KEY,
    task_instance_id    VARCHAR(24) NOT NULL REFERENCES task_instances (id) ON DELETE CASCADE,
    inventory_device_id VARCHAR(128) NOT NULL,
    name                VARCHAR(256),
    part_number         VARCHAR(128),
    serial_number       VARCHAR(128),
    manufacturer        VARCHAR(256),
    model_number        VARCHAR(128),
    category            VARCHAR(128),
    equipment_type      VARCHAR(128),
    resource_status     VARCHAR(64),
    device_type         VARCHAR(128),
    created_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_tasks_devices_task_device UNIQUE (task_instance_id, inventory_device_id)
);

CREATE INDEX idx_tasks_devices_task ON tasks_devices (task_instance_id);
CREATE INDEX idx_tasks_devices_device ON tasks_devices (inventory_device_id);
