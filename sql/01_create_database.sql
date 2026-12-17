-- 医院信息管理系统：数据库与数据表创建脚本
-- 唯一结构依据：项目根目录 DATABASE_DESIGN.md
-- 环境要求：MySQL 8.0.16+，InnoDB，utf8mb4 / utf8mb4_general_ci
-- 本脚本不包含 DROP、数据删除或级联删除操作。

CREATE DATABASE IF NOT EXISTS `hospital_management`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `hospital_management`;
SET NAMES utf8mb4 COLLATE utf8mb4_general_ci;

-- 1. 手术室表：先创建被 nurse、surgery 引用的基础表。
CREATE TABLE `operating_room` (
    `room_no` VARCHAR(20) NOT NULL COMMENT '手术室编号',
    `type` VARCHAR(30) NULL DEFAULT NULL COMMENT '手术室类型',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`room_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='手术室表';

-- 2. 医生表。
CREATE TABLE `doctor` (
    `doctor_no` VARCHAR(20) NOT NULL COMMENT '医生工号',
    `name` VARCHAR(50) NOT NULL COMMENT '姓名',
    `title` VARCHAR(30) NOT NULL COMMENT '职称',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`doctor_no`),
    KEY `idx_doctor_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='医生表';

-- 3. 护士表：room_no 仅表示固定归属手术室，不限制实际参与手术。
CREATE TABLE `nurse` (
    `nurse_no` VARCHAR(20) NOT NULL COMMENT '护士工号',
    `name` VARCHAR(50) NOT NULL COMMENT '姓名',
    `title` VARCHAR(30) NOT NULL COMMENT '职称',
    `room_no` VARCHAR(20) NULL DEFAULT NULL COMMENT '固定归属手术室编号',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`nurse_no`),
    KEY `idx_nurse_name` (`name`),
    CONSTRAINT `fk_nurse_operating_room`
        FOREIGN KEY (`room_no`) REFERENCES `operating_room` (`room_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='护士表';

-- 4. 病床表：is_vacant 仅表示病床当前是否空闲。
CREATE TABLE `bed` (
    `bed_id` VARCHAR(20) NOT NULL COMMENT '病床编号',
    `ward_no` VARCHAR(20) NOT NULL COMMENT '病房号',
    `bed_no` VARCHAR(10) NOT NULL COMMENT '病房内床位号',
    `type` VARCHAR(20) NULL DEFAULT NULL COMMENT '病床类型',
    `is_vacant` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '空床标志：1=空闲，0=占用',
    `nurse_no` VARCHAR(20) NULL DEFAULT NULL COMMENT '负责护士工号',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`bed_id`),
    UNIQUE KEY `uk_bed_ward_bed` (`ward_no`, `bed_no`),
    KEY `idx_bed_ward_vacant` (`ward_no`, `is_vacant`),
    CONSTRAINT `chk_bed_is_vacant` CHECK (`is_vacant` IN (0, 1)),
    CONSTRAINT `fk_bed_nurse`
        FOREIGN KEY (`nurse_no`) REFERENCES `nurse` (`nurse_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='病床表';

-- 5. 病人表：simple 设计，一条记录代表一次住院。
CREATE TABLE `patient` (
    `admission_no` VARCHAR(20) NOT NULL COMMENT '住院号',
    `name` VARCHAR(50) NOT NULL COMMENT '姓名',
    `gender` CHAR(1) NOT NULL COMMENT '性别：M=男，F=女',
    `address` VARCHAR(200) NULL DEFAULT NULL COMMENT '家庭地址',
    `ward_no` VARCHAR(20) NULL DEFAULT NULL COMMENT '病房编号快照，不是外键',
    `bed_id` VARCHAR(20) NULL DEFAULT NULL COMMENT '本次住院分配病床，出院后保留历史值',
    `admission_date` DATE NOT NULL COMMENT '入院日期',
    `discharge_date` DATE NULL DEFAULT NULL COMMENT '出院日期，NULL 表示在院',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`admission_no`),
    KEY `idx_patient_name` (`name`),
    CONSTRAINT `chk_patient_gender` CHECK (`gender` IN ('M', 'F')),
    CONSTRAINT `chk_patient_discharge_date`
        CHECK (`discharge_date` IS NULL OR `discharge_date` >= `admission_date`),
    CONSTRAINT `fk_patient_bed`
        FOREIGN KEY (`bed_id`) REFERENCES `bed` (`bed_id`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='病人住院记录表';

-- 6. 手术表。
CREATE TABLE `surgery` (
    `surgery_no` VARCHAR(20) NOT NULL COMMENT '手术编号',
    `type` VARCHAR(50) NOT NULL COMMENT '手术类型或名称',
    `surgery_date` DATE NOT NULL COMMENT '手术日期',
    `start_time` TIME NULL DEFAULT NULL COMMENT '计划开始时间',
    `cost` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '手术费用',
    `room_no` VARCHAR(20) NOT NULL COMMENT '手术室编号',
    `doctor_no` VARCHAR(20) NOT NULL COMMENT '主刀医生工号',
    `admission_no` VARCHAR(20) NOT NULL COMMENT '住院号',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`surgery_no`),
    KEY `idx_surgery_date` (`surgery_date`),
    CONSTRAINT `chk_surgery_cost` CHECK (`cost` >= 0),
    CONSTRAINT `fk_surgery_operating_room`
        FOREIGN KEY (`room_no`) REFERENCES `operating_room` (`room_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT `fk_surgery_doctor`
        FOREIGN KEY (`doctor_no`) REFERENCES `doctor` (`doctor_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT `fk_surgery_patient`
        FOREIGN KEY (`admission_no`) REFERENCES `patient` (`admission_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='手术表';

-- 7. 诊断书表：diagnosis_date 为实际开具时间，created_at 为记录创建时间。
CREATE TABLE `diagnosis` (
    `diagnosis_no` VARCHAR(20) NOT NULL COMMENT '诊断书编号',
    `department` VARCHAR(30) NOT NULL COMMENT '科别',
    `diagnosis_text` VARCHAR(500) NOT NULL COMMENT '诊断结论',
    `diagnosis_date` DATETIME NOT NULL COMMENT '医生实际开具诊断书的时间',
    `doctor_no` VARCHAR(20) NOT NULL COMMENT '出具医生工号',
    `admission_no` VARCHAR(20) NOT NULL COMMENT '住院号',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '数据库记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`diagnosis_no`),
    KEY `idx_diagnosis_department` (`department`),
    CONSTRAINT `fk_diagnosis_doctor`
        FOREIGN KEY (`doctor_no`) REFERENCES `doctor` (`doctor_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT `fk_diagnosis_patient`
        FOREIGN KEY (`admission_no`) REFERENCES `patient` (`admission_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='诊断书表';

-- 8. 收据表。
CREATE TABLE `receipt` (
    `receipt_no` VARCHAR(20) NOT NULL COMMENT '收据编号',
    `item` VARCHAR(100) NOT NULL COMMENT '收费项目',
    `amount` DECIMAL(10,2) NOT NULL COMMENT '收费金额',
    `cashier` VARCHAR(50) NOT NULL COMMENT '收款员姓名或系统用户名',
    `pay_date` DATE NOT NULL COMMENT '收款日期',
    `admission_no` VARCHAR(20) NOT NULL COMMENT '住院号',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`receipt_no`),
    KEY `idx_receipt_pay_date` (`pay_date`),
    CONSTRAINT `chk_receipt_amount` CHECK (`amount` >= 0),
    CONSTRAINT `fk_receipt_patient`
        FOREIGN KEY (`admission_no`) REFERENCES `patient` (`admission_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='收据表';

-- 9. 协助表：both 设计，医生和护士有且仅有一方参与该条协助记录。
CREATE TABLE `assistance` (
    `assistance_no` VARCHAR(20) NOT NULL COMMENT '协助编号',
    `surgery_no` VARCHAR(20) NOT NULL COMMENT '手术编号',
    `doctor_no` VARCHAR(20) NULL DEFAULT NULL COMMENT '协助医生工号',
    `nurse_no` VARCHAR(20) NULL DEFAULT NULL COMMENT '协助护士工号',
    `role` VARCHAR(30) NOT NULL COMMENT '协助角色',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`assistance_no`),
    UNIQUE KEY `uk_assistance_surgery_doctor` (`surgery_no`, `doctor_no`),
    UNIQUE KEY `uk_assistance_surgery_nurse` (`surgery_no`, `nurse_no`),
    CONSTRAINT `chk_assistance_assistant_identity` CHECK (
        (`doctor_no` IS NOT NULL AND `nurse_no` IS NULL)
        OR (`doctor_no` IS NULL AND `nurse_no` IS NOT NULL)
    ),
    CONSTRAINT `fk_assistance_surgery`
        FOREIGN KEY (`surgery_no`) REFERENCES `surgery` (`surgery_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT `fk_assistance_doctor`
        FOREIGN KEY (`doctor_no`) REFERENCES `doctor` (`doctor_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT `fk_assistance_nurse`
        FOREIGN KEY (`nurse_no`) REFERENCES `nurse` (`nurse_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='手术协助表';

-- 10. 处方表：single 设计，一行代表一张处方中的一种药品。
CREATE TABLE `prescription` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '处方药品行主键',
    `prescription_no` VARCHAR(20) NOT NULL COMMENT '处方单号，同张处方可跨行重复',
    `drug_name` VARCHAR(100) NOT NULL COMMENT '药品名称',
    `spec` VARCHAR(100) NOT NULL DEFAULT '' COMMENT '药品规格，无规格时使用空字符串',
    `quantity` INT NOT NULL COMMENT '药品数量',
    `cost` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '该行药品费用',
    `admission_no` VARCHAR(20) NOT NULL COMMENT '住院号',
    `doctor_no` VARCHAR(20) NOT NULL COMMENT '开方医生工号',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间，兼作开方时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_prescription_line` (`prescription_no`, `drug_name`, `spec`),
    KEY `idx_prescription_drug` (`drug_name`),
    CONSTRAINT `chk_prescription_quantity` CHECK (`quantity` > 0),
    CONSTRAINT `chk_prescription_cost` CHECK (`cost` >= 0),
    CONSTRAINT `fk_prescription_patient`
        FOREIGN KEY (`admission_no`) REFERENCES `patient` (`admission_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT `fk_prescription_doctor`
        FOREIGN KEY (`doctor_no`) REFERENCES `doctor` (`doctor_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='处方药品行表';

-- 11. 系统用户表：管理员不关联业务人员，其余角色仅关联对应业务记录。
CREATE TABLE `sys_user` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户 ID',
    `username` VARCHAR(50) NOT NULL COMMENT '登录用户名',
    `password` VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
    `role` VARCHAR(20) NOT NULL COMMENT 'ADMIN/DOCTOR/NURSE/PATIENT',
    `doctor_no` VARCHAR(20) NULL DEFAULT NULL COMMENT 'DOCTOR 角色关联医生工号',
    `nurse_no` VARCHAR(20) NULL DEFAULT NULL COMMENT 'NURSE 角色关联护士工号',
    `admission_no` VARCHAR(20) NULL DEFAULT NULL COMMENT 'PATIENT 角色关联住院号',
    `status` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '状态：1=启用，0=停用',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_sys_user_username` (`username`),
    UNIQUE KEY `uk_sys_user_doctor_no` (`doctor_no`),
    UNIQUE KEY `uk_sys_user_nurse_no` (`nurse_no`),
    UNIQUE KEY `uk_sys_user_admission_no` (`admission_no`),
    CONSTRAINT `chk_sys_user_role`
        CHECK (`role` IN ('ADMIN', 'DOCTOR', 'NURSE', 'PATIENT')),
    CONSTRAINT `chk_sys_user_status` CHECK (`status` IN (0, 1)),
    CONSTRAINT `chk_sys_user_role_business` CHECK (
        (`role` = 'ADMIN' AND `doctor_no` IS NULL AND `nurse_no` IS NULL AND `admission_no` IS NULL)
        OR (`role` = 'DOCTOR' AND `doctor_no` IS NOT NULL AND `nurse_no` IS NULL AND `admission_no` IS NULL)
        OR (`role` = 'NURSE' AND `nurse_no` IS NOT NULL AND `doctor_no` IS NULL AND `admission_no` IS NULL)
        OR (`role` = 'PATIENT' AND `admission_no` IS NOT NULL AND `doctor_no` IS NULL AND `nurse_no` IS NULL)
    ),
    CONSTRAINT `fk_sys_user_doctor`
        FOREIGN KEY (`doctor_no`) REFERENCES `doctor` (`doctor_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT `fk_sys_user_nurse`
        FOREIGN KEY (`nurse_no`) REFERENCES `nurse` (`nurse_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT `fk_sys_user_patient`
        FOREIGN KEY (`admission_no`) REFERENCES `patient` (`admission_no`)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='系统用户表';
