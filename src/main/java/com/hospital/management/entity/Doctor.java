package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 医生（对应表 doctor）。
 */
@Data
@TableName("doctor")
public class Doctor {

    /** 医生工号，业务主键，非自增 */
    @TableId(value = "doctor_no", type = IdType.INPUT)
    private String doctorNo;

    /** 姓名 */
    private String name;

    /** 职称 */
    private String title;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
