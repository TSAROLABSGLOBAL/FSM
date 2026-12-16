-- WFM integrated schema (PostgreSQL) — operational tables for vendors, technicians, orders, processes, tasks

CREATE TABLE vendors (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    name VARCHAR(255) NOT NULL,
    description TEXT,
    contact_email VARCHAR(255),
    contact_phone VARCHAR(64),
    address TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'active',
    capabilities JSONB NOT NULL DEFAULT '[]',
    service_areas JSONB NOT NULL DEFAULT '[]',
    technician_count INT NOT NULL DEFAULT 0,
    lead_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE technicians (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL,
    phone VARCHAR(64),
    vendor_id VARCHAR(24) REFERENCES vendors(id),
    skills JSONB NOT NULL DEFAULT '[]',
    status VARCHAR(32) NOT NULL DEFAULT 'active',
    experience_years INT NOT NULL DEFAULT 0,
    availability JSONB NOT NULL DEFAULT '{}',
    location JSONB NOT NULL DEFAULT '{}',
    calendar JSONB NOT NULL DEFAULT '[]',
    max_concurrent_tasks INT NOT NULL DEFAULT 3,
    current_task_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_technicians_email ON technicians (LOWER(email));
CREATE INDEX idx_technicians_status ON technicians (status);
CREATE INDEX idx_technicians_vendor_id ON technicians (vendor_id);

CREATE TABLE leads (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255),
    phone VARCHAR(64),
    vendor_id VARCHAR(24) REFERENCES vendors(id),
    managed_technicians JSONB NOT NULL DEFAULT '[]',
    max_managed_technicians INT NOT NULL DEFAULT 10,
    current_managed_count INT NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL DEFAULT 'active',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE orders (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    external_id VARCHAR(128) NOT NULL,
    source VARCHAR(64),
    payload JSONB NOT NULL DEFAULT '{}',
    status VARCHAR(32),
    priority VARCHAR(32),
    description TEXT,
    customer_id VARCHAR(128),
    raw_payload TEXT,
    payload_type VARCHAR(32),
    processes JSONB NOT NULL DEFAULT '[]',
    process_instances JSONB NOT NULL DEFAULT '[]',
    identified_processes JSONB NOT NULL DEFAULT '[]',
    identified_tasks JSONB NOT NULL DEFAULT '[]',
    total_tasks INT NOT NULL DEFAULT 0,
    completed_tasks INT NOT NULL DEFAULT 0,
    response_data JSONB,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by VARCHAR(128),
    updated_by VARCHAR(128)
);

CREATE INDEX idx_orders_external_id ON orders (external_id);
CREATE INDEX idx_orders_status ON orders (status);
CREATE INDEX idx_orders_created_at ON orders (created_at DESC);

CREATE TABLE process_instances (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    process_id VARCHAR(128) NOT NULL,
    order_id VARCHAR(24) REFERENCES orders(id),
    external_order_id VARCHAR(128),
    input_data JSONB NOT NULL DEFAULT '{}',
    priority VARCHAR(32) DEFAULT 'medium',
    status VARCHAR(32) DEFAULT 'pending',
    current_state VARCHAR(128),
    execution_id VARCHAR(128),
    execution_data JSONB NOT NULL DEFAULT '{}',
    error_message TEXT,
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    tasks JSONB NOT NULL DEFAULT '[]',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by VARCHAR(128),
    updated_by VARCHAR(128)
);

CREATE INDEX idx_process_instances_order_id ON process_instances (order_id);
CREATE INDEX idx_process_instances_tenant_status ON process_instances (tenant_id, status);

CREATE TABLE task_instances (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    task_definition_id VARCHAR(128),
    process_instance_id VARCHAR(24) REFERENCES process_instances(id),
    bpmn_task_id VARCHAR(128),
    name VARCHAR(255),
    task_type VARCHAR(64),
    input_data JSONB NOT NULL DEFAULT '{}',
    required_skills JSONB NOT NULL DEFAULT '[]',
    estimated_duration_minutes INT NOT NULL DEFAULT 60,
    priority VARCHAR(32) DEFAULT 'medium',
    status VARCHAR(32) DEFAULT 'pending',
    assigned_technician_id VARCHAR(24),
    assigned_lead_id VARCHAR(24),
    scheduled_start TIMESTAMPTZ,
    scheduled_end TIMESTAMPTZ,
    actual_start TIMESTAMPTZ,
    actual_end TIMESTAMPTZ,
    location JSONB,
    output_data JSONB NOT NULL DEFAULT '{}',
    notes TEXT,
    error_message TEXT,
    order_id VARCHAR(24),
    process_definition_key VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_task_instances_process ON task_instances (process_instance_id);
CREATE INDEX idx_task_instances_technician ON task_instances (tenant_id, assigned_technician_id);
CREATE INDEX idx_task_instances_status ON task_instances (tenant_id, status);

CREATE TABLE process_rules (
    id VARCHAR(24) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    order_type VARCHAR(128),
    process_template_id VARCHAR(128),
    metadata JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE jobs (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    tasks JSONB NOT NULL DEFAULT '[]',
    priority VARCHAR(32) DEFAULT 'medium',
    sla_hours INT NOT NULL DEFAULT 24,
    status VARCHAR(32) DEFAULT 'pending',
    scheduled_start TIMESTAMPTZ,
    scheduled_end TIMESTAMPTZ,
    assigned_analyst VARCHAR(24),
    order_id VARCHAR(24),
    scheduling_strategy VARCHAR(64) DEFAULT 'skill_based',
    created_by VARCHAR(128),
    updated_by VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE analysts (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255),
    skills JSONB NOT NULL DEFAULT '[]',
    availability JSONB NOT NULL DEFAULT '{}',
    status VARCHAR(32) DEFAULT 'active',
    max_concurrent_jobs INT NOT NULL DEFAULT 5,
    current_job_count INT NOT NULL DEFAULT 0,
    created_by VARCHAR(128),
    updated_by VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE scheduling_appointments (
    id VARCHAR(24) PRIMARY KEY,
    service_location JSONB NOT NULL DEFAULT '{}',
    window_data JSONB NOT NULL DEFAULT '{}',
    required_skills JSONB NOT NULL DEFAULT '[]',
    duration_minutes INT NOT NULL DEFAULT 60,
    state VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_by VARCHAR(128),
    assigned_technician_id VARCHAR(24),
    assigned_by VARCHAR(128),
    assigned_at VARCHAR(64),
    manual BOOLEAN NOT NULL DEFAULT FALSE,
    cancellation_reason TEXT,
    cancelled_at VARCHAR(64),
    cancelled_by VARCHAR(128),
    unassigned_at VARCHAR(64),
    unassigned_by VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_scheduling_appointments_state ON scheduling_appointments (state);

CREATE TABLE scheduling_config (
    id VARCHAR(24) PRIMARY KEY,
    weights JSONB NOT NULL DEFAULT '{}',
    avg_speed_kmh DOUBLE PRECISION NOT NULL DEFAULT 40.0
);

CREATE TABLE notifications (
    id VARCHAR(24) PRIMARY KEY,
    notification_uuid VARCHAR(64),
    recipient_id VARCHAR(64),
    recipients JSONB NOT NULL DEFAULT '[]',
    event VARCHAR(128),
    title VARCHAR(512),
    message TEXT,
    data JSONB NOT NULL DEFAULT '{}',
    channels JSONB NOT NULL DEFAULT '[]',
    read_flag BOOLEAN NOT NULL DEFAULT FALSE,
    tenant_id VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ
);

CREATE INDEX idx_notifications_recipient ON notifications (recipient_id);
CREATE INDEX idx_notifications_created_at ON notifications (created_at DESC);

CREATE TABLE push_tokens (
    id VARCHAR(24) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    tenant_id VARCHAR(64),
    expo_push_token VARCHAR(512) NOT NULL,
    platform VARCHAR(32) DEFAULT 'unknown',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_push_tokens_user ON push_tokens (user_id);
