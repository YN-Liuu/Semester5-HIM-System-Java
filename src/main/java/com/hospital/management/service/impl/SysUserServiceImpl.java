package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.SysUser;
import com.hospital.management.mapper.SysUserMapper;
import com.hospital.management.service.SysUserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 系统用户服务实现（sys_user）。
 */
@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements SysUserService {

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String ROLE_DOCTOR = "DOCTOR";
    private static final String ROLE_NURSE = "NURSE";
    private static final String ROLE_PATIENT = "PATIENT";

    /** 启用状态 */
    private static final int STATUS_ENABLED = 1;

    private final PasswordEncoder passwordEncoder;

    public SysUserServiceImpl(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public AuthResult authenticate(String username, String rawPassword) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isEmpty()) {
            return AuthResult.invalidCredentials();
        }

        // 只以用户名作为 SQL 条件，明文密码与哈希均不进入 SQL，也不会被日志打印
        SysUser user = lambdaQuery()
                .eq(SysUser::getUsername, username.trim())
                .one();

        if (user == null || user.getPassword() == null
                || !passwordEncoder.matches(rawPassword, user.getPassword())) {
            return AuthResult.invalidCredentials();
        }

        // 凭据正确后再判断停用状态，避免未通过密码校验就泄露账号状态
        if (user.getStatus() == null || user.getStatus() != STATUS_ENABLED) {
            return AuthResult.disabled();
        }

        String role = user.getRole();
        if (role == null) {
            return AuthResult.invalidCredentials();
        }

        String businessId = switch (role) {
            case ROLE_ADMIN -> null;
            case ROLE_DOCTOR -> user.getDoctorNo();
            case ROLE_NURSE -> user.getNurseNo();
            case ROLE_PATIENT -> user.getAdmissionNo();
            // 数据库 CHECK 已限制角色取值，此处对异常数据做防御
            default -> null;
        };

        boolean knownRole = ROLE_ADMIN.equals(role) || ROLE_DOCTOR.equals(role)
                || ROLE_NURSE.equals(role) || ROLE_PATIENT.equals(role);
        boolean businessMissing = businessId == null || businessId.isBlank();

        // 医生/护士/病人必须关联业务记录，避免构建不完整的登录会话
        if (!knownRole || (!ROLE_ADMIN.equals(role) && businessMissing)) {
            return AuthResult.invalidCredentials();
        }

        return AuthResult.success(new LoginUser(user.getId(), user.getUsername(), role, businessId));
    }
}
