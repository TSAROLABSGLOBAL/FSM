-- Links a task instance to an assigned inventory (UIM) device.
-- UIM remains the system of record for device state; WFM stores the assignment reference only.
ALTER TABLE task_instances
    ADD COLUMN inventory_device_id   VARCHAR(128),
    ADD COLUMN inventory_device_name VARCHAR(256);

CREATE INDEX idx_task_instances_inventory_device
    ON task_instances (inventory_device_id);
