package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 系统用户（对应表 sys_user）。
 * 四种角色 ADMIN / DOCTOR / NURSE / PATIENT，管理员不关联业务人员。
 */
@Data
@TableName("sys_user")
public class SysUser {

    /** 用户 ID，数据库自增 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 登录用户名，全局唯一 */
    private String username;

    /** BCrypt 密码哈希，禁止存放明文密码 */
    private String password;

    /** 角色：ADMIN / DOCTOR / NURSE / PATIENT */
    private String role;

    /** DOCTOR 角色关联的医生工号，其他角色为空 */
    private String doctorNo;

    /** NURSE 角色关联的护士工号，其他角色为空 */
    private String nurseNo;

    /** PATIENT 角色关联的住院号，其他角色为空 */
    private String admissionNo;

    /** 状态：1=启用，0=停用 */
    private Integer status;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
