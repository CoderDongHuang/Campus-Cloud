-- Apply on physical MySQL after V24. Existing rows retain compatible fallback values.
USE campus_user;
DROP PROCEDURE IF EXISTS add_student_column;
DELIMITER //
CREATE PROCEDURE add_student_column(IN target_db VARCHAR(64), IN target_table VARCHAR(64),
 IN target_column VARCHAR(64), IN definition_text VARCHAR(255))
BEGIN
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=target_db
     AND table_name=target_table AND column_name=target_column) THEN
  SET @student_ddl=CONCAT('ALTER TABLE ',target_db,'.',target_table,' ADD COLUMN ',target_column,' ',definition_text);
  PREPARE student_statement FROM @student_ddl;
  EXECUTE student_statement;
  DEALLOCATE PREPARE student_statement;
 END IF;
END//
DELIMITER ;
CALL add_student_column('campus_user','sys_user','cover','VARCHAR(500) NULL');
CALL add_student_column('campus_payment','pay_refund','refund_time','DATETIME NULL');
CALL add_student_column('order_db0','maintenance_request','contact_name','VARCHAR(50) NULL');
CALL add_student_column('order_db0','maintenance_request','contact_phone','VARCHAR(20) NULL');
CALL add_student_column('order_db1','maintenance_request','contact_name','VARCHAR(50) NULL');
CALL add_student_column('order_db1','maintenance_request','contact_phone','VARCHAR(20) NULL');
CALL add_student_column('order_db2','maintenance_request','contact_name','VARCHAR(50) NULL');
CALL add_student_column('order_db2','maintenance_request','contact_phone','VARCHAR(20) NULL');
CALL add_student_column('order_db3','maintenance_request','contact_name','VARCHAR(50) NULL');
CALL add_student_column('order_db3','maintenance_request','contact_phone','VARCHAR(20) NULL');
DROP PROCEDURE add_student_column;
