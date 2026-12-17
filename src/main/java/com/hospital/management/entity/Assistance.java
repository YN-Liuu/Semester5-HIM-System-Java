package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 手术协助记录（对应表 assistance）。
 * both 设计：协助人员可以是医生，也可以是护士，二者有且仅有一个非空。
 */
@Data
@TableName("assistance")
public class Assistance {

    /** 协助编号，业务主键，非自增 */
    @TableId(value = "assistance_no", type = IdType.INPUT)
    private String assistanceNo;

    /** 手术编号 */
    private String surgeryNo;
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      
    /** 协助医生工号；为 null 表示本次协助由护士执行 */
    private String doctorNo;

    /** 协助护士工号；为 null 表示本次协助由医生执行 */
    private String nurseNo;

    /** 协助角色 */
    private String role;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
