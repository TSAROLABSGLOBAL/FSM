-- Devices a technician has marked faulty on a task.
-- UIM remains the system of record for fault status; WFM stores the selection,
-- fault reason, and notes so the Task Details pane can list them after reload.

CREATE TABLE task_faulty_devices (
    id                   VARCHAR(24) PRIMARY KEY,
    task_instance_id     VARCHAR(24) NOT NULL REFERENCES task_instances (id) ON DELETE CASCADE,
    inventory_device_id  VARCHAR(128) NOT NULL,
    name                 VARCHAR(256),
    part_number          VARCHAR(128),
    serial_number        VARCHAR(128),
    mac_id               VARCHAR(64),
    asset_tag            VARCHAR(128),
    model_number         VARCHAR(128),
    manufacturer         VARCHAR(256),
    category             VARCHAR(128),
    equipment_type       VARCHAR(128),
    resource_status      VARCHAR(64),
    lifecycle_sub_state  VARCHAR(64),
    device_type          VARCHAR(128),
    fault_reason         VARCHAR(64) NOT NULL,
    notes                VARCHAR(1024),
    created_at           TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_task_faulty_devices_task_device UNIQUE (task_instance_id, inventory_device_id)
);

CREATE INDEX idx_task_faulty_devices_task ON task_faulty_devices (task_instance_id);
CREATE INDEX idx_task_faulty_devices_device ON task_faulty_devices (inventory_device_id);
