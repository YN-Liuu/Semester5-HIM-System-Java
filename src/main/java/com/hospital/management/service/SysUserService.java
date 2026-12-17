package com.hospital.management.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.SysUser;

/**
 * 系统用户服务接口（sys_user）。
 */
public interface SysUserService extends IService<SysUser> {

    /**
     * 登录认证：按用户名查询账号，在 Java 层比对 BCrypt 密码。
     *
     * @param username    登录用户名
     * @param rawPassword 用户输入的明文密码，仅用于比对，不落库、不记录日志
     * @return 认证结果，成功时携带 LoginUser
     */
    AuthResult authenticate(String username, String rawPassword);

    /**
     * 认证状态。
     */
    enum AuthStatus {
        /** 认证成功 */
        SUCCESS,
        /** 用户名不存在或密码错误（对外不区分） */
        INVALID_CREDENTIALS,
        /** 账号已停用 */
        DISABLED
    }

    /**
     * 认证结果。
     */
    record AuthResult(AuthStatus status, LoginUser loginUser) {

        public static AuthResult success(LoginUser loginUser) {
            return new AuthResult(AuthStatus.SUCCESS, loginUser);
        }

        public static AuthResult invalidCredentials() {
            return new AuthResult(AuthStatus.INVALID_CREDENTIALS, null);
        }

        public static AuthResult disabled() {
            return new AuthResult(AuthStatus.DISABLED, null);
        }
    }
}
