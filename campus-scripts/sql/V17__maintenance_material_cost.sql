-- Execute after V16 on physical MySQL. Safe to run repeatedly.
USE order_db0;
DROP PROCEDURE IF EXISTS add_maintenance_cost_column;
DELIMITER //
CREATE PROCEDURE add_maintenance_cost_column(
    IN p_schema_name VARCHAR(64),
    IN p_table_name VARCHAR(64),
    IN p_column_name VARCHAR(64),
    IN p_column_definition VARCHAR(255)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns AS existing_column
        WHERE existing_column.table_schema = p_schema_name
          AND existing_column.table_name = p_table_name
          AND existing_column.column_name = p_column_name
    ) THEN
        SET @maintenance_cost_sql = CONCAT(
            'ALTER TABLE `', p_schema_name, '`.`', p_table_name, '` ADD COLUMN `',
            p_column_name, '` ', p_column_definition
        );
        PREPARE maintenance_cost_statement FROM @maintenance_cost_sql;
        EXECUTE maintenance_cost_statement;
        DEALLOCATE PREPARE maintenance_cost_statement;
    END IF;
END//
DELIMITER ;

CALL add_maintenance_cost_column('order_db0', 'maintenance_material', 'average_unit_cost', 'DECIMAL(14,4) NOT NULL DEFAULT 0.0000');
CALL add_maintenance_cost_column('order_db0', 'maintenance_material_log', 'unit_cost', 'DECIMAL(14,4) NOT NULL DEFAULT 0.0000');
CALL add_maintenance_cost_column('order_db0', 'maintenance_material_log', 'total_cost', 'DECIMAL(18,2) NOT NULL DEFAULT 0.00');
CALL add_maintenance_cost_column('order_db1', 'maintenance_material', 'average_unit_cost', 'DECIMAL(14,4) NOT NULL DEFAULT 0.0000');
CALL add_maintenance_cost_column('order_db1', 'maintenance_material_log', 'unit_cost', 'DECIMAL(14,4) NOT NULL DEFAULT 0.0000');
CALL add_maintenance_cost_column('order_db1', 'maintenance_material_log', 'total_cost', 'DECIMAL(18,2) NOT NULL DEFAULT 0.00');
CALL add_maintenance_cost_column('order_db2', 'maintenance_material', 'average_unit_cost', 'DECIMAL(14,4) NOT NULL DEFAULT 0.0000');
CALL add_maintenance_cost_column('order_db2', 'maintenance_material_log', 'unit_cost', 'DECIMAL(14,4) NOT NULL DEFAULT 0.0000');
CALL add_maintenance_cost_column('order_db2', 'maintenance_material_log', 'total_cost', 'DECIMAL(18,2) NOT NULL DEFAULT 0.00');
CALL add_maintenance_cost_column('order_db3', 'maintenance_material', 'average_unit_cost', 'DECIMAL(14,4) NOT NULL DEFAULT 0.0000');
CALL add_maintenance_cost_column('order_db3', 'maintenance_material_log', 'unit_cost', 'DECIMAL(14,4) NOT NULL DEFAULT 0.0000');
CALL add_maintenance_cost_column('order_db3', 'maintenance_material_log', 'total_cost', 'DECIMAL(18,2) NOT NULL DEFAULT 0.00');

DROP PROCEDURE add_maintenance_cost_column;
