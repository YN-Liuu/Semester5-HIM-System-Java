package com.hospital.management.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 登录会话对象，存放于 HttpSession。
 * 仅保留身份识别所需的最小字段，不包含密码或密码哈希。
 */
@Data
@AllArgsConstructor
public class LoginUser {

    /** Session 属性名，统一使用该常量 */
    public static final String SESSION_KEY = "LOGIN_USER";

    /** 用户 ID（sys_user.id） */
    private Long userId;

    /** 登录用户名 */
    private String username;

    /** 角色：ADMIN / DOCTOR / NURSE / PATIENT */
    private String role;

    /** 业务标识：ADMIN 为 null，DOCTOR 为 doctor_no，NURSE 为 nurse_no，PATIENT 为 admission_no */
    private String businessId;
}
