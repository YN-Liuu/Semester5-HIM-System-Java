package com.hospital.management.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.SysUser;

import java.util.List;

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
     * 自助注册：仅允许注册医生、护士、病人三种角色，且必须绑定已存在的业务编号。
     * 管理员账号不开放注册，避免通过注册页面获得全局权限。
     *
     * @param username        登录用户名
     * @param rawPassword     明文密码，落库前经 BCrypt 编码
     * @param confirmPassword 确认密码，用于二次校验
     * @param role            注册角色：DOCTOR / NURSE / PATIENT
     * @param businessId      业务编号：医生工号 / 护士工号 / 住院号
     * @return 注册结果，失败时携带面向用户的提示信息
     */
    RegisterResult register(String username, String rawPassword, String confirmPassword,
                            String role, String businessId);

    /**
     * 注册结果。
     */
    record RegisterResult(boolean success, String message) {

        public static RegisterResult ok() {
            return new RegisterResult(true, null);
        }

        public static RegisterResult fail(String message) {
            return new RegisterResult(false, message);
        }
    }

    /**
     * 查询待审核账号：status=0 且角色为医生/护士/病人，按创建时间倒序。
     *
     * @return 待审核账号列表（页面只展示用户名、角色、业务编号等非敏感字段）
     */
    List<SysUser> listPending();

    /**
     * 审核通过：仅将 status 由 0 条件更新为 1。
     *
     * @param id         待审核账号 ID
     * @param operatorId 执行审核的管理员 ID，仅用于日志
     * @return 审核结果
     */
    ReviewResult approve(Long id, Long operatorId);

    /**
     * 拒绝申请：物理删除待审核账号，释放用户名与业务编号占用。
     *
     * @param id         待审核账号 ID
     * @param operatorId 执行审核的管理员 ID，仅用于日志
     * @return 审核结果
     */
    ReviewResult reject(Long id, Long operatorId);

    /**
     * 审核操作结果。
     */
    record ReviewResult(boolean success, String message) {

        public static ReviewResult ok(String message) {
            return new ReviewResult(true, message);
        }

        public static ReviewResult fail(String message) {
            return new ReviewResult(false, message);
        }
    }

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
