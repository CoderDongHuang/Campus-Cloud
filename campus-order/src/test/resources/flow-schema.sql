CREATE TABLE t_order(
              order_id BIGINT NOT NULL,
              tenant_id BIGINT NOT NULL DEFAULT 0,
              order_no VARCHAR(32) NOT NULL,
              user_id BIGINT NOT NULL,
              sku_id BIGINT NOT NULL,
              spu_id BIGINT NOT NULL,
              address_id BIGINT,
              status VARCHAR(20) NOT NULL DEFAULT 'PENDING_PAY',
              original_amount DECIMAL(10,2),
              discount_amount DECIMAL(10,2) DEFAULT 0,
              actual_amount DECIMAL(10,2) NOT NULL,
              coupon_id BIGINT,
              worker_id BIGINT,
              appointment_time DATETIME,
              paid_time DATETIME,
              accepted_time DATETIME,
              complete_time DATETIME,
              cancel_time DATETIME,
              cancel_reason VARCHAR(500),
              version INT DEFAULT 0,
              create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
              update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
              PRIMARY KEY (order_id),
              KEY test_index_1 (tenant_id, user_id, status, create_time),
              KEY test_index_2 (worker_id, status)
            );
CREATE TABLE t_order_snapshot(
              snapshot_id BIGINT NOT NULL,
              tenant_id BIGINT NOT NULL DEFAULT 0,
              order_id BIGINT NOT NULL,
              order_no VARCHAR(32),
              snapshot_data TEXT,
              create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
              PRIMARY KEY (snapshot_id),
              KEY test_index_3 (order_id)
            );
CREATE TABLE IF NOT EXISTS t_order_log (
 log_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0, order_no VARCHAR(32),
 from_status VARCHAR(20), to_status VARCHAR(20), operator_id BIGINT, remark VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(log_id), KEY test_index_4(tenant_id,order_no)
);
CREATE TABLE IF NOT EXISTS t_order_refund (
 refund_id BIGINT NOT NULL, order_id BIGINT NOT NULL, tenant_id BIGINT NOT NULL DEFAULT 0,
 order_no VARCHAR(32), user_id BIGINT, refund_amount DECIMAL(10,2), reason VARCHAR(500), status VARCHAR(20),
 apply_time DATETIME, audit_time DATETIME, complete_time DATETIME,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 PRIMARY KEY(refund_id), KEY test_index_5(tenant_id,status)
);
CREATE TABLE tenant_operation_guard (tenant_id BIGINT NOT NULL, operation_key VARCHAR(40) NOT NULL, PRIMARY KEY(tenant_id, operation_key));
CREATE TABLE IF NOT EXISTS aftercare_case (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, order_id BIGINT NOT NULL, order_no VARCHAR(32) NOT NULL,
 user_id BIGINT NOT NULL, worker_id BIGINT, active_order_id BIGINT, request_id VARCHAR(64) NOT NULL, type VARCHAR(20) NOT NULL,
 reason VARCHAR(500) NOT NULL, status VARCHAR(20) NOT NULL, resolution VARCHAR(500), appeal_count INT NOT NULL DEFAULT 0,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_request(tenant_id,user_id,request_id), UNIQUE KEY uk_active_order(tenant_id,active_order_id), KEY idx_order(tenant_id,order_id,status)
);
CREATE TABLE IF NOT EXISTS aftercare_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, case_id BIGINT NOT NULL, operator_id BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL, remark VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 KEY idx_case(tenant_id,case_id,id)
);
CREATE TABLE IF NOT EXISTS maintenance_space (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, parent_id BIGINT, space_type VARCHAR(20) NOT NULL,
 space_code VARCHAR(64) NOT NULL, name VARCHAR(120) NOT NULL, location_desc VARCHAR(255), status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_space_code(tenant_id,space_code), KEY idx_space_parent(tenant_id,parent_id)
);
CREATE TABLE IF NOT EXISTS campus_asset (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, space_id BIGINT NOT NULL, asset_code VARCHAR(64) NOT NULL,
 name VARCHAR(120) NOT NULL, category VARCHAR(64) NOT NULL, public_facility TINYINT NOT NULL DEFAULT 1, warranty_until DATE,
 status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_asset_code(tenant_id,asset_code), KEY idx_asset_space(tenant_id,space_id,status)
);
CREATE TABLE IF NOT EXISTS maintenance_sla_policy (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, priority VARCHAR(20) NOT NULL,
 response_minutes INT NOT NULL, arrival_minutes INT NOT NULL, resolution_minutes INT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_sla_priority(tenant_id,priority)
);
CREATE TABLE IF NOT EXISTS maintenance_request (
 contact_name VARCHAR(50), contact_phone VARCHAR(20),
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, request_no VARCHAR(32) NOT NULL,
 request_id VARCHAR(64) NOT NULL, user_id BIGINT NOT NULL, space_id BIGINT NOT NULL, asset_id BIGINT, worker_id BIGINT,
 scheduled_start_at DATETIME, scheduled_end_at DATETIME, required_skill VARCHAR(64),
 title VARCHAR(120) NOT NULL, description VARCHAR(1000) NOT NULL, priority VARCHAR(20) NOT NULL,
 payer VARCHAR(20) NOT NULL DEFAULT 'SCHOOL', fee_amount DECIMAL(10,2) NOT NULL DEFAULT 0,
 payment_status VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED', status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
 response_due_at DATETIME NOT NULL, arrival_due_at DATETIME NOT NULL, resolution_due_at DATETIME NOT NULL,
 responded_at DATETIME, arrived_at DATETIME, resolved_at DATETIME, sla_state VARCHAR(32) NOT NULL DEFAULT 'ON_TRACK',
 escalation_level INT NOT NULL DEFAULT 0, checkin_note VARCHAR(500), checkin_photo VARCHAR(500), result_text VARCHAR(1000),
 before_photos VARCHAR(2000), after_photos VARCHAR(2000), labor_minutes INT,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_request_no(tenant_id,request_no), UNIQUE KEY uk_request_id(tenant_id,user_id,request_id),
 KEY idx_request_status(tenant_id,status,priority), KEY idx_request_worker(tenant_id,worker_id,status),
 KEY idx_request_sla(tenant_id,status,response_due_at,arrival_due_at,resolution_due_at)
);
CREATE TABLE IF NOT EXISTS maintenance_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, request_id BIGINT NOT NULL, actor_id BIGINT NOT NULL,
 action VARCHAR(32) NOT NULL, from_status VARCHAR(24), to_status VARCHAR(24), detail VARCHAR(1000),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, KEY idx_maintenance_log(tenant_id,request_id,id)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_profile (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_maintenance_worker_profile(tenant_id,worker_id)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_schedule (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL, day_of_week INT NOT NULL,
 start_time TIME NOT NULL, end_time TIME NOT NULL, valid_from DATE NOT NULL, valid_until DATE NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, KEY idx_worker_schedule(tenant_id,worker_id,day_of_week)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_skill (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL, skill_code VARCHAR(64) NOT NULL,
 status VARCHAR(20) NOT NULL, reviewed_by BIGINT, reviewed_at DATETIME, review_note VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_worker_skill(tenant_id,worker_id,skill_code), KEY idx_worker_skill_review(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_area (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL, space_id BIGINT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_worker_area(tenant_id,worker_id,space_id)
);
CREATE TABLE IF NOT EXISTS maintenance_worker_leave (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, worker_id BIGINT NOT NULL,
 starts_at DATETIME NOT NULL, ends_at DATETIME NOT NULL, reason VARCHAR(500) NOT NULL, status VARCHAR(20) NOT NULL,
 reviewed_by BIGINT, reviewed_at DATETIME, review_note VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, KEY idx_worker_leave(tenant_id,worker_id,status,starts_at,ends_at), KEY idx_worker_leave_review(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_material (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, material_code VARCHAR(64) NOT NULL,
 name VARCHAR(120) NOT NULL, unit VARCHAR(20) NOT NULL, stock_quantity INT NOT NULL DEFAULT 0,
 average_unit_cost DECIMAL(14,4) NOT NULL DEFAULT 0.0000,
 status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_material_code(tenant_id,material_code), KEY idx_material_status(tenant_id,status)
);
CREATE TABLE IF NOT EXISTS maintenance_supplier (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, supplier_code VARCHAR(64) NOT NULL,
 name VARCHAR(120) NOT NULL, contact_name VARCHAR(64) NOT NULL, contact_phone VARCHAR(32) NOT NULL,
 service_scope VARCHAR(500), status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_supplier_code(tenant_id,supplier_code)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, request_id VARCHAR(64) NOT NULL,
 purchase_no VARCHAR(32) NOT NULL, creator_id BIGINT NOT NULL, supplier_id BIGINT NOT NULL,
 supplier_code VARCHAR(64) NOT NULL, supplier_name VARCHAR(120) NOT NULL, contract_id BIGINT,
 contract_no VARCHAR(64), contract_title VARCHAR(120), contract_terms VARCHAR(2000), payment_days INT, payment_due_on DATE, note VARCHAR(500),
 expected_delivery_on DATE, requested_delivery_on DATE,
 status VARCHAR(20) NOT NULL DEFAULT 'OPEN', total_amount DECIMAL(18,2) NOT NULL,
 paid_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00,
 receiver_id BIGINT, received_at DATETIME, cancelled_by BIGINT, cancelled_at DATETIME, cancel_reason VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_purchase_request(tenant_id,request_id),
 UNIQUE KEY uk_purchase_no(tenant_id,purchase_no), KEY idx_purchase_status(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_contract (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, supplier_id BIGINT NOT NULL,
 contract_no VARCHAR(64) NOT NULL, title VARCHAR(120) NOT NULL, starts_on DATE NOT NULL, ends_on DATE NOT NULL,
 payment_days INT NOT NULL DEFAULT 0, terms VARCHAR(2000) NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_contract_no(tenant_id,contract_no), KEY idx_contract_supplier(tenant_id,supplier_id,status)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase_payment (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL,
 request_id VARCHAR(64) NOT NULL, amount DECIMAL(18,2) NOT NULL, payment_reference VARCHAR(100) NOT NULL,
 note VARCHAR(500), recorder_id BIGINT NOT NULL, application_id BIGINT, channel VARCHAR(32), channel_trade_no VARCHAR(100),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_purchase_payment_request(tenant_id,purchase_id,request_id),
 UNIQUE KEY uk_purchase_payment_reference(tenant_id,purchase_id,payment_reference)
);
CREATE TABLE IF NOT EXISTS maintenance_payment_application (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, request_id VARCHAR(64) NOT NULL,
 amount DECIMAL(18,2) NOT NULL, note VARCHAR(500), applicant_id BIGINT NOT NULL, status VARCHAR(32) NOT NULL,
 reviewer_id BIGINT, reviewed_at DATETIME, review_note VARCHAR(500), channel VARCHAR(32), channel_trade_no VARCHAR(100),
 paid_at DATETIME, payment_id BIGINT, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_payment_application_request(tenant_id,purchase_id,request_id), KEY idx_payment_application_status(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_payment_reversal (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, payment_id BIGINT NOT NULL,
 request_id VARCHAR(64) NOT NULL, amount DECIMAL(18,2) NOT NULL, return_reference VARCHAR(100) NOT NULL, reason VARCHAR(500) NOT NULL,
 applicant_id BIGINT NOT NULL, status VARCHAR(32) NOT NULL, reviewer_id BIGINT, reviewed_at DATETIME, review_note VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_payment_reversal_request(tenant_id,payment_id,request_id), KEY idx_payment_reversal_status(tenant_id,status,id)
);
CREATE TABLE IF NOT EXISTS maintenance_payment_reminder (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, reminder_date DATE NOT NULL,
 payment_due_on DATE NOT NULL, remaining_amount DECIMAL(18,2) NOT NULL, status VARCHAR(20) NOT NULL, acknowledged_on DATE,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_payment_reminder_daily(tenant_id,purchase_id,reminder_date)
);
CREATE TABLE IF NOT EXISTS maintenance_supplier_statement (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, supplier_id BIGINT NOT NULL, supplier_code VARCHAR(64) NOT NULL,
 supplier_name VARCHAR(120) NOT NULL, period_start DATE NOT NULL, period_end DATE NOT NULL, purchase_count INT NOT NULL,
 purchase_amount DECIMAL(18,2) NOT NULL, payment_amount DECIMAL(18,2) NOT NULL, reversal_amount DECIMAL(18,2) NOT NULL,
 remaining_amount DECIMAL(18,2) NOT NULL, archived_by BIGINT NOT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_supplier_statement_period(tenant_id,supplier_id,period_start)
);
CREATE TABLE IF NOT EXISTS maintenance_supplier_statement_line (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, statement_id BIGINT NOT NULL, purchase_id BIGINT NOT NULL,
 purchase_no VARCHAR(32) NOT NULL, payment_due_on DATE, purchase_amount DECIMAL(18,2) NOT NULL, paid_amount DECIMAL(18,2) NOT NULL,
 reversed_amount DECIMAL(18,2) NOT NULL, remaining_amount DECIMAL(18,2) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 KEY idx_statement_line(tenant_id,statement_id,id)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase_item (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL,
 material_id BIGINT NOT NULL, material_code VARCHAR(64) NOT NULL, material_name VARCHAR(120) NOT NULL,
 unit VARCHAR(20) NOT NULL, quantity INT NOT NULL, unit_price DECIMAL(10,2) NOT NULL,
 received_quantity INT NOT NULL DEFAULT 0, rejected_quantity INT NOT NULL DEFAULT 0,
 quote_id BIGINT, quote_no VARCHAR(64), quote_lead_days INT,
 line_amount DECIMAL(14,2) NOT NULL, stock_operation_id VARCHAR(64) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_purchase_material(tenant_id,purchase_id,material_id),
 UNIQUE KEY uk_purchase_stock_operation(tenant_id,stock_operation_id)
);
CREATE TABLE IF NOT EXISTS maintenance_material_log (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, operation_id VARCHAR(64) NOT NULL,
 material_id BIGINT NOT NULL, request_id BIGINT, actor_id BIGINT NOT NULL, action VARCHAR(20) NOT NULL,
 quantity INT NOT NULL, unit_cost DECIMAL(14,4) NOT NULL DEFAULT 0.0000,
 total_cost DECIMAL(18,2) NOT NULL DEFAULT 0.00, note VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_material_operation(tenant_id,operation_id), KEY idx_material_history(tenant_id,material_id,id),
 KEY idx_material_request(tenant_id,request_id,id)
);
CREATE TABLE IF NOT EXISTS maintenance_quote (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, supplier_id BIGINT NOT NULL, material_id BIGINT NOT NULL,
 quote_no VARCHAR(64) NOT NULL, unit_price DECIMAL(10,2) NOT NULL, min_quantity INT NOT NULL, lead_days INT NOT NULL,
 valid_from DATE NOT NULL, valid_until DATE NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', note VARCHAR(500),
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_quote_no(tenant_id,quote_no), KEY idx_quote_compare(tenant_id,material_id,status)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase_receipt (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, request_id VARCHAR(64) NOT NULL,
 receiver_id BIGINT NOT NULL, note VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_receipt_request(tenant_id,purchase_id,request_id)
);
CREATE TABLE IF NOT EXISTS maintenance_purchase_receipt_line (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, purchase_id BIGINT NOT NULL, receipt_id BIGINT NOT NULL,
 item_id BIGINT NOT NULL, material_id BIGINT NOT NULL, accepted_quantity INT NOT NULL, rejected_quantity INT NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_receipt_item(tenant_id,receipt_id,item_id), KEY idx_receipt_purchase(tenant_id,purchase_id)
);
CREATE TABLE IF NOT EXISTS maintenance_inspection_plan (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, asset_id BIGINT NOT NULL, worker_id BIGINT NOT NULL,
 title VARCHAR(120) NOT NULL, inspection_interval_days INT NOT NULL, next_inspection_on DATE NOT NULL,
 checklist VARCHAR(2000) NOT NULL, maintenance_interval_days INT, next_maintenance_on DATE, status VARCHAR(20) NOT NULL,
 create_time DATETIME DEFAULT CURRENT_TIMESTAMP, update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 is_deleted TINYINT DEFAULT 0, UNIQUE KEY uk_inspection_plan_asset(tenant_id,asset_id),
 KEY idx_inspection_plan_due(tenant_id,status,next_inspection_on), KEY idx_maintenance_due(tenant_id,status,next_maintenance_on)
);
CREATE TABLE IF NOT EXISTS maintenance_inspection_task (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, plan_id BIGINT NOT NULL, asset_id BIGINT NOT NULL,
 worker_id BIGINT NOT NULL, scheduled_on DATE NOT NULL, status VARCHAR(20) NOT NULL, checklist_result VARCHAR(8000),
 result_note VARCHAR(1000), completed_by BIGINT, completed_at DATETIME, abnormal TINYINT NOT NULL DEFAULT 0,
 maintenance_request_id BIGINT, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_inspection_task_date(tenant_id,plan_id,scheduled_on),
 KEY idx_inspection_task_worker(tenant_id,worker_id,status,scheduled_on), KEY idx_inspection_task_asset(tenant_id,asset_id,scheduled_on)
);
CREATE TABLE IF NOT EXISTS maintenance_reminder (
 id BIGINT NOT NULL PRIMARY KEY, tenant_id BIGINT NOT NULL DEFAULT 0, plan_id BIGINT NOT NULL, asset_id BIGINT NOT NULL,
 due_on DATE NOT NULL, status VARCHAR(20) NOT NULL, acknowledged_by BIGINT, acknowledged_at DATETIME,
 completed_on DATE, note VARCHAR(500), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, is_deleted TINYINT DEFAULT 0,
 UNIQUE KEY uk_maintenance_reminder_due(tenant_id,plan_id,due_on), KEY idx_maintenance_reminder_status(tenant_id,status,due_on)
);
