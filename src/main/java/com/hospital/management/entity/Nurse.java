package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 护士（对应表 nurse）。
 */
@Data
@TableName("nurse")
public class Nurse {

    /** 护士工号，业务主键，非自增 */
    @TableId(value = "nurse_no", type = IdType.INPUT)
    private String nurseNo;

    /** 姓名 */
    private String name;

    /** 职称 */
    private String title;

    /** 固定归属的手术室编号，为 null 表示未固定归属；不代表护士只能参与该手术室的手术 */
    private String roomNo;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
