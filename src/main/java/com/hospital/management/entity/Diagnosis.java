package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 诊断书（对应表 diagnosis）。
 */
@Data
@TableName("diagnosis")
public class Diagnosis {

    /** 诊断书编号，业务主键，非自增 */
    @TableId(value = "diagnosis_no", type = IdType.INPUT)
    private String diagnosisNo;

    /** 科别 */
    private String department;

    /** 诊断结论 */
    private String diagnosisText;

    /** 医生实际开具诊断书的时间，不等于记录创建时间 */
    private LocalDateTime diagnosisDate;

    /** 出具医生工号 */
    private String doctorNo;

    /** 住院号 */
    private String admissionNo;

    /** 数据库记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
